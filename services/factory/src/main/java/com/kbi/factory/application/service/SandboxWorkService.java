package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.BuildAssignment;
import com.kbi.factory.application.port.in.ClaimBuildUseCase;
import com.kbi.factory.application.port.in.ReportBuildUseCase;
import com.kbi.factory.application.service.ports.BuildPorts;
import com.kbi.factory.domain.exception.BuildNotFoundException;
import com.kbi.factory.domain.model.BuildResult;
import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeVersion;
import com.kbi.factory.domain.model.ProjectPom;
import com.kbi.factory.domain.model.ProjectTree;
import com.kbi.factory.domain.model.Scaffold;
import com.kbi.factory.domain.model.SourceFile;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Hands builds to the sandbox runner and takes its verdicts (PRD-009 FR-004, FR-007). */
public final class SandboxWorkService implements ClaimBuildUseCase, ReportBuildUseCase {

  private static final String POM = "pom.xml";

  private final BuildPorts ports;
  private final Clock clock;

  /** Wires the service to its ports. */
  public SandboxWorkService(BuildPorts ports, Clock clock) {
    this.ports = ports;
    this.clock = clock;
  }

  @Override
  public Optional<BuildAssignment> claim(List<UUID> holding, int freeSlots) {
    Instant now = clock.instant();
    ports.queue().seen(holding, now);
    return freeSlots > 0 ? ports.queue().claimNext(now).map(this::assignment) : Optional.empty();
  }

  @Override
  public void report(UUID buildId, BuildResult result) {
    Instant now = clock.instant();
    CodeBuild build =
        ports
            .queue()
            .find(buildId)
            .filter(found -> found.status() == BuildStatus.CLAIMED)
            .orElseThrow(BuildNotFoundException::new);
    if (!ports.queue().finish(buildId, result, now)) {
      throw new BuildNotFoundException();
    }
    Instant claimed = Optional.ofNullable(build.times().claimedAt()).orElse(now);
    ports.metrics().built(result.status(), Duration.between(claimed, now));
    if (result.status() == BuildStatus.OUTAGE) {
      ports.metrics().outage();
    }
  }

  private BuildAssignment assignment(CodeBuild build) {
    Scaffold scaffold = ports.scaffolds().find(build.projectId(), build.runId()).orElseThrow();
    List<String> libraries =
        ports
            .code()
            .find(build.projectId(), build.codeVersion())
            .map(CodeVersion::libraries)
            .orElseThrow();
    ProjectTree tree = ProjectTree.of(scaffold, ports.code().changes(build.runId()));
    List<SourceFile> files =
        tree.files().entrySet().stream().map(file -> file(file, libraries)).toList();
    return new BuildAssignment(build.id(), files, libraries);
  }

  private static SourceFile file(Map.Entry<String, String> file, List<String> libraries) {
    String text =
        POM.equals(file.getKey())
            ? ProjectPom.withLibraries(file.getValue(), libraries)
            : file.getValue();
    return new SourceFile(file.getKey(), text);
  }
}
