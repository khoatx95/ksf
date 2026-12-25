package com.kbi.sandbox.application.service;

import com.kbi.sandbox.application.port.out.BuildMetrics;
import com.kbi.sandbox.application.port.out.LibraryMirror;
import com.kbi.sandbox.application.port.out.Sandbox;
import com.kbi.sandbox.application.port.out.SandboxSession;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.BuildVerdict;
import com.kbi.sandbox.domain.model.BuildWork;
import com.kbi.sandbox.domain.model.MavenLog;
import com.kbi.sandbox.domain.model.PhaseResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Builds one project in a sandbox and judges it (PRD-009 FR-001 to FR-004). */
public final class BuildService {

  private final Sandbox sandbox;
  private final LibraryMirror mirror;
  private final BuildMetrics metrics;
  private final Clock clock;
  private final Duration limit;

  /** A build that takes longer than {@code limit} is stopped (NFR-001). */
  public BuildService(
      Sandbox sandbox, LibraryMirror mirror, BuildMetrics metrics, Clock clock, Duration limit) {
    this.sandbox = sandbox;
    this.mirror = mirror;
    this.metrics = metrics;
    this.clock = clock;
    this.limit = limit;
  }

  /** The verdict; an outage is one of them, so this does not fail. */
  public BuildVerdict build(BuildWork work) {
    Instant started = clock.instant();
    BuildVerdict verdict = verdict(work, started.plus(limit));
    metrics.built(verdict.outcome(), Duration.between(started, clock.instant()));
    return verdict;
  }

  private BuildVerdict verdict(BuildWork work, Instant deadline) {
    try {
      List<String> missing = mirror.missing(work.libraries());
      if (!missing.isEmpty()) {
        return BuildVerdict.missing(missing, "");
      }
      return inSandbox(work, deadline);
    } catch (SandboxUnavailableException e) {
      return BuildVerdict.outage("The sandbox is not available: " + e.getMessage(), "");
    }
  }

  private BuildVerdict inSandbox(BuildWork work, Instant deadline) {
    try (SandboxSession session = sandbox.open(work.id())) {
      PhaseResult built = session.build(work.files(), left(deadline));
      if (!built.succeeded()) {
        return judge(built, built.log());
      }
      PhaseResult tested = session.test(work.files(), left(deadline));
      String log = built.log() + tested.log();
      return tested.succeeded() ? BuildVerdict.passed(log) : judge(tested, log);
    }
  }

  private Duration left(Instant deadline) {
    Duration left = Duration.between(clock.instant(), deadline);
    return left.isNegative() ? Duration.ZERO : left;
  }

  private BuildVerdict judge(PhaseResult failed, String log) {
    if (failed.timedOut()) {
      String stopped = "The build was stopped after " + limit.toSeconds() + " seconds";
      return BuildVerdict.failed(List.of(stopped), log);
    }
    if (failed.outOfMemory()) {
      return BuildVerdict.failed(List.of("The build ran out of memory"), log);
    }
    if (!mirror.reachable()) {
      return BuildVerdict.outage("The library mirror does not answer", log);
    }
    if (MavenLog.transferFailed(failed.log())) {
      return BuildVerdict.outage("The library mirror could not fetch a library", log);
    }
    List<String> missing = MavenLog.missingArtifacts(failed.log());
    return missing.isEmpty()
        ? BuildVerdict.failed(MavenLog.errors(failed.log()), log)
        : BuildVerdict.missing(missing, log);
  }
}
