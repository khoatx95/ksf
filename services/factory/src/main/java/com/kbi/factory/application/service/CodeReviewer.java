package com.kbi.factory.application.service;

import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.SubmissionChecker;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.CodeVersion;
import com.kbi.factory.domain.model.DesignRevision;
import com.kbi.factory.domain.model.FileChange;
import com.kbi.factory.domain.model.Finding;
import com.kbi.factory.domain.model.MainSnapshot;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RuleScore;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.Scaffold;
import com.kbi.factory.domain.model.ScanReport;
import com.kbi.factory.domain.model.SourceFile;
import com.kbi.factory.domain.model.SpecOutline;
import com.kbi.factory.domain.model.TestInventory;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Puts the review of a built code version together (PRD-010): what the sandbox's scanners found,
 * the score of each rule of the approved spec and the tests that are gone.
 */
public final class CodeReviewer {

  private final CodeStore code;
  private final ScaffoldStore scaffolds;
  private final SubmissionReader versions;
  private final SubmissionChecker checker;
  private final MainStore main;

  /** Reads what a review is compared with through the ports. */
  public CodeReviewer(
      CodeStore code,
      ScaffoldStore scaffolds,
      SubmissionReader versions,
      SubmissionChecker checker,
      MainStore main) {
    this.main = main;
    this.code = code;
    this.scaffolds = scaffolds;
    this.versions = versions;
    this.checker = checker;
  }

  /** The rules of the spec that some test is tagged with: those that can be mutation tested. */
  List<String> rulesToMeasure(CodeBuild build, CodeVersion version) {
    return specRules(build.projectId(), build.runId()).stream()
        .filter(version.rules()::contains)
        .toList();
  }

  CodeReview review(CodeBuild build, ScanReport scan, Instant at) {
    CodeVersion version = code.find(build.projectId(), build.codeVersion()).orElseThrow();
    List<String> rules = specRules(build.projectId(), build.runId());
    return new CodeReview(
        build.id(),
        build.projectId(),
        build.runId(),
        build.codeVersion(),
        version.treeDigest(),
        identified(build, scan.findings()),
        RuleScore.of(rules, version.rules(), scan.mutants()),
        deletedTests(build),
        at);
  }

  /**
   * Each finding with an id made of what was found and the text of its line, so that it keeps it
   * while the line only moves, and loses it when the line changes (PRD-011 FR-005).
   */
  private List<Finding> identified(CodeBuild build, List<Finding> findings) {
    Map<String, List<String>> lines = new HashMap<>();
    return findings.stream()
        .map(finding -> {
          List<String> file = lines.computeIfAbsent(finding.path(), path -> linesOf(build, path));
          String line =
              finding.line() > 0 && finding.line() <= file.size()
                  ? file.get(finding.line() - 1).strip()
                  : "line " + finding.line();
          return finding.identified(
              digest(finding.kind() + "\n" + finding.rule() + "\n" + finding.path() + "\n" + line));
        })
        .toList();
  }

  private List<String> linesOf(CodeBuild build, String path) {
    Optional<FileChange> change = code.latestChange(build.runId(), build.codeVersion(), path);
    String text =
        change.isPresent()
            ? change.get().text()
            : scaffolds
                .find(build.projectId(), build.runId())
                .flatMap(scaffold -> scaffold.file(path))
                .map(SourceFile::text)
                .orElse(null);
    return text == null ? List.of() : text.lines().toList();
  }

  private static String digest(String text) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("The platform has no SHA-256", e);
    }
  }

  /** The rules of the spec that the approved design was made from. */
  private List<String> specRules(ProjectId projectId, RunId runId) {
    DesignRevision design =
        versions.findDesign(projectId, versions.latestDesign(runId).orElseThrow()).orElseThrow();
    String spec = versions.findSpec(projectId, design.specVersion()).orElseThrow();
    SpecOutline outline = checker.checkSpec(spec).outline();
    if (outline == null) {
      throw new IllegalStateException("The approved spec no longer meets its schema");
    }
    return outline.ruleIds();
  }

  /**
   * The tests that the scaffolded project or any version of the run up to this one had and this one
   * does not.
   */
  private List<String> deletedTests(CodeBuild build) {
    Scaffold scaffold = scaffolds.find(build.projectId(), build.runId()).orElseThrow();
    Map<String, String> tree = new LinkedHashMap<>();
    Set<String> before = new TreeSet<>(TestInventory.of(scaffold.files()));
    scaffold.files().forEach(file -> tree.put(file.path(), file.text()));
    for (FileChange change : code.testChanges(build.runId(), build.codeVersion())) {
      String text = change.text();
      if (text == null) {
        tree.remove(change.path());
      } else {
        tree.put(change.path(), text);
        before.addAll(TestInventory.of(change.path(), text));
      }
    }
    List<SourceFile> now = new ArrayList<>();
    tree.forEach((path, text) -> now.add(new SourceFile(path, text)));
    before.removeAll(TestInventory.of(now));
    before.removeAll(removedOnMain(build));
    return List.copyOf(before);
  }

  /** The tests that {@code main} lost since the run was scaffolded: the run did not delete them. */
  private Set<String> removedOnMain(CodeBuild build) {
    Optional<MainSnapshot> from = main.atScaffold(build.projectId(), build.runId());
    if (from.isEmpty()) {
      return Set.of();
    }
    Set<String> removed = new TreeSet<>(tests(from.get()));
    main.latest(build.projectId(), build.runId())
        .ifPresent(latest -> removed.removeAll(tests(latest)));
    return removed;
  }

  private static List<String> tests(MainSnapshot snapshot) {
    return List.copyOf(
        TestInventory.of(
            snapshot.files().stream()
                .map(file -> new SourceFile(file.path(), file.text()))
                .toList()));
  }
}
