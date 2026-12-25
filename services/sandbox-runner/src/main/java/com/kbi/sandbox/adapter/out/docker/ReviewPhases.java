package com.kbi.sandbox.adapter.out.docker;

import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.Finding;
import com.kbi.sandbox.domain.model.MutationResult;
import com.kbi.sandbox.domain.model.PhaseResult;
import com.kbi.sandbox.domain.model.ProjectFile;
import com.kbi.sandbox.domain.model.RuleMutants;
import com.kbi.sandbox.domain.model.ScanResult;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** The phases that review code that built (PRD-010): the scanners and the mutation tests. */
final class ReviewPhases {

  private static final String REPORT = "/tmp/report.json";

  private final BuildContainers own;
  private final Containers containers;
  private final SandboxSettings settings;
  private final Specifications specifications;

  ReviewPhases(
      BuildContainers own,
      Containers containers,
      SandboxSettings settings,
      Specifications specifications) {
    this.own = own;
    this.containers = containers;
    this.settings = settings;
    this.specifications = specifications;
  }

  ScanResult scan(List<ProjectFile> files, Duration limit) {
    final Instant deadline = Instant.now().plus(limit);
    String secrets =
        own.create(
            "-secrets",
            specifications.scanner(settings.images().secrets(), settings.commands().secrets()));
    own.copy(secrets, Archives.project(files));
    containers.start(secrets);
    PhaseResult found = containers.finish(secrets, limit);
    if (!found.succeeded()) {
      return new ScanResult(found, List.of());
    }
    final List<Finding> findings = new ArrayList<>(Reports.secrets(report(secrets)));
    String security =
        own.create(
            "-security",
            specifications.scanner(settings.images().security(), settings.commands().security()));
    own.copy(security, Archives.scanned(files));
    containers.start(security);
    PhaseResult checked = containers.finish(security, left(deadline));
    if (!checked.succeeded()) {
      return new ScanResult(checked, List.of());
    }
    findings.addAll(Reports.security(report(security)));
    return new ScanResult(checked, findings);
  }

  MutationResult mutate(List<ProjectFile> files, List<String> rules, Duration limit) {
    String id =
        own.create(
            "-mutation",
            specifications.builder(
                settings.commands().mutation(), List.of("RULES=" + String.join(" ", rules))));
    own.copy(id, Archives.project(files));
    containers.start(id);
    PhaseResult result = containers.finish(id, limit);
    if (!result.succeeded()) {
      return new MutationResult(result, List.of());
    }
    // A rule without a report has no code that its tests run.
    List<RuleMutants> measured =
        rules.stream()
            .map(rule ->
                own.read(id, "/tmp/mutations/" + rule + "/mutations.xml")
                    .map(report -> Reports.mutations(rule, report))
                    .orElseGet(() -> new RuleMutants(rule, 0, 0)))
            .toList();
    return new MutationResult(result, measured);
  }

  private static Duration left(Instant deadline) {
    Duration left = Duration.between(Instant.now(), deadline);
    return left.isNegative() ? Duration.ZERO : left;
  }

  private byte[] report(String id) {
    return own.read(id, REPORT)
        .orElseThrow(() -> new SandboxUnavailableException("A scanner wrote no report"));
  }
}
