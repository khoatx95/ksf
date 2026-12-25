package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.domain.model.CodeFilePath;
import com.kbi.factory.domain.model.FileChange;
import com.kbi.factory.domain.model.MainFilePath;
import com.kbi.factory.domain.model.MainSnapshot;
import com.kbi.factory.domain.model.ProjectFilePath;
import com.kbi.factory.domain.model.ProjectTree;
import com.kbi.factory.domain.model.Reapplication;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.Scaffold;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * What the agent that holds a run may read for it: the input and the rules, with the design stages
 * the spec and design it has (PRD-005), and once scaffolded the project and its locked list
 * (PRD-007 FR-005). Once code is submitted, the files are the project as it stands (PRD-008).
 */
public final class TaskFiles {

  private final SubmissionReader submissions;
  private final ScaffoldStore scaffolds;
  private final boolean designStages;
  private final @Nullable CodeStore code;
  private final MainStore main;

  /**
   * Reads from the stores; {@code designStages} as PRD-005 sets it, and without a {@code code}
   * store the run takes no code.
   */
  public TaskFiles(
      SubmissionReader submissions,
      ScaffoldStore scaffolds,
      boolean designStages,
      @Nullable CodeStore code,
      MainStore main) {
    this.main = main;
    this.code = code;
    this.submissions = submissions;
    this.scaffolds = scaffolds;
    this.designStages = designStages;
  }

  AgentTask task(Run run, RunClaim claim, @Nullable String rejection) {
    List<String> files = new ArrayList<>();
    files.add(ProjectFilePath.input(run.inputVersion()));
    files.add(ProjectFilePath.CODING_RULES);
    Integer specVersion = designStages ? designFiles(run, files) : null;
    Optional<Scaffold> scaffold = scaffolds.find(run.projectId(), run.id());
    Integer codeVersion =
        scaffold.isPresent() && code != null ? code.latestVersion(run.id()) : null;
    String returned = null;
    if (scaffold.isPresent()) {
      returned = projectFiles(run, scaffold.get(), codeVersion, files);
    } else {
      mainFiles(run, files);
    }
    List<String> locked = scaffold.map(Scaffold::locked).orElse(List.of());
    return new AgentTask(
        run, claim, files, specVersion, joined(returned, rejection), locked, codeVersion);
  }

  /** While an existing product is designed, what its {@code main} holds (PRD-014 FR-001). */
  private void mainFiles(Run run, List<String> files) {
    main.latest(run.projectId(), run.id())
        .filter(MainSnapshot::isProduct)
        .ifPresent(product ->
            product
                .files()
                .forEach(file -> files.add(new MainFilePath(run.id(), file.path()).path())));
  }

  private static @Nullable String joined(@Nullable String first, @Nullable String second) {
    if (first == null) {
      return second;
    }
    return second == null ? first : first + "\n" + second;
  }

  /**
   * Adds every file of the project: under its code version once a version wrote it. Returns what
   * reapplying the run onto {@code main} left for the agent; null when there is nothing.
   */
  private @Nullable String projectFiles(
      Run run, Scaffold scaffold, @Nullable Integer codeVersion, List<String> files) {
    List<FileChange> changes =
        code == null || codeVersion == null ? List.of() : code.changes(run.id());
    Set<String> written = changes.stream().map(FileChange::path).collect(Collectors.toSet());
    ProjectTree tree = ProjectTree.of(scaffold, changes);
    tree.files()
        .keySet()
        .forEach(path ->
            files.add(
                codeVersion != null && written.contains(path)
                    ? new CodeFilePath(codeVersion, path).path()
                    : ProjectFilePath.scaffold(run.id(), path)));
    return codeVersion == null ? null : returned(run, tree, codeVersion);
  }

  private @Nullable String returned(Run run, ProjectTree tree, int codeVersion) {
    List<String> marked =
        tree.files().entrySet().stream()
            .filter(file -> Reapplication.marked(file.getValue()))
            .map(Map.Entry::getKey)
            .toList();
    if (!marked.isEmpty()) {
      return "main changed and your code was reapplied to it. Resolve the conflicts marked in: "
          + String.join(", ", marked)
          + ".";
    }
    return codeVersion > 0 && main.reappliedVersion(run.id()) == codeVersion
        ? "main changed and your code was reapplied to it as version "
            + codeVersion
            + ". Check it and submit; a change without files accepts it."
        : null;
  }

  /** Adds the spec schema, spec and design of the run; returns its latest spec version. */
  private @Nullable Integer designFiles(Run run, List<String> files) {
    files.add(ProjectFilePath.SPEC_SCHEMA);
    OptionalInt spec = submissions.latestSpec(run.id());
    if (spec.isPresent()) {
      files.add(ProjectFilePath.spec(spec.getAsInt()));
    }
    OptionalInt design = submissions.latestDesign(run.id());
    if (design.isPresent()) {
      int version = design.getAsInt();
      submissions
          .designFiles(run.projectId(), version)
          .forEach(file -> files.add(ProjectFilePath.design(version, file)));
    }
    return spec.isPresent() ? spec.getAsInt() : null;
  }
}
