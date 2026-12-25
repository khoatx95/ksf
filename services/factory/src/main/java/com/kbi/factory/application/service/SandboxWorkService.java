package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.BuildAssignment;
import com.kbi.factory.application.port.in.ClaimBuildUseCase;
import com.kbi.factory.application.port.in.ReportBuildUseCase;
import com.kbi.factory.application.service.ports.BuildPorts;
import com.kbi.factory.domain.exception.BuildNotFoundException;
import com.kbi.factory.domain.model.BuildResult;
import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.CodeVersion;
import com.kbi.factory.domain.model.ProjectPom;
import com.kbi.factory.domain.model.ProjectTree;
import com.kbi.factory.domain.model.Scaffold;
import com.kbi.factory.domain.model.ScanReport;
import com.kbi.factory.domain.model.SourceFile;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Hands builds to the sandbox runner and takes its verdicts (PRD-009 FR-004, FR-007). */
public final class SandboxWorkService implements ClaimBuildUseCase, ReportBuildUseCase {

  private static final String POM = "pom.xml";

  private final BuildPorts ports;
  private final Clock clock;
  private final @Nullable CodeReviewer reviewer;

  /** Wires the service to its ports; {@code reviewer} only when code is reviewed (PRD-010). */
  public SandboxWorkService(BuildPorts ports, Clock clock, @Nullable CodeReviewer reviewer) {
    this.ports = ports;
    this.clock = clock;
    this.reviewer = reviewer;
  }

  @Override
  public Optional<BuildAssignment> claim(List<UUID> holding, int freeSlots) {
    Instant now = clock.instant();
    ports.queue().seen(holding, now);
    return freeSlots > 0 ? ports.queue().claimNext(now).map(this::assignment) : Optional.empty();
  }

  @Override
  public void report(UUID buildId, BuildResult reported, @Nullable ScanReport scan) {
    Instant now = clock.instant();
    CodeBuild build =
        ports
            .queue()
            .find(buildId)
            .filter(found -> found.status() == BuildStatus.CLAIMED)
            .orElseThrow(BuildNotFoundException::new);
    // A pass that skipped the review asked for is no pass.
    boolean unreviewed =
        reviewer != null && scan == null && reported.status() == BuildStatus.PASSED;
    BuildResult result =
        unreviewed ? BuildResult.outage("The sandbox runner returned no review") : reported;
    CodeReview review =
        reviewer != null && scan != null && result.status() == BuildStatus.PASSED
            ? reviewer.review(build, scan, now)
            : null;
    if (!ports.queue().finish(buildId, result, review, now)) {
      throw new BuildNotFoundException();
    }
    if (review != null) {
      ports.metrics().reviewed(review);
    }
    Instant claimed = Optional.ofNullable(build.times().claimedAt()).orElse(now);
    ports.metrics().built(result.status(), Duration.between(claimed, now));
    if (result.status() == BuildStatus.OUTAGE) {
      ports.metrics().outage();
    }
  }

  private BuildAssignment assignment(CodeBuild build) {
    Scaffold scaffold = ports.scaffolds().find(build.projectId(), build.runId()).orElseThrow();
    CodeVersion version = ports.code().find(build.projectId(), build.codeVersion()).orElseThrow();
    List<String> libraries = version.libraries();
    ProjectTree tree = ProjectTree.of(scaffold, ports.code().changes(build.runId()));
    List<SourceFile> files =
        tree.files().entrySet().stream().map(file -> file(file, libraries)).toList();
    return new BuildAssignment(
        build.id(),
        files,
        libraries,
        reviewer == null ? null : reviewer.rulesToMeasure(build, version));
  }

  private static SourceFile file(Map.Entry<String, String> file, List<String> libraries) {
    String text =
        POM.equals(file.getKey())
            ? ProjectPom.withLibraries(file.getValue(), libraries)
            : file.getValue();
    return new SourceFile(file.getKey(), text);
  }
}
