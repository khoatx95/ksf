package com.kbi.sandbox.application.service;

import com.kbi.sandbox.application.port.out.BuildMetrics;
import com.kbi.sandbox.application.port.out.LibraryMirror;
import com.kbi.sandbox.application.port.out.Sandbox;
import com.kbi.sandbox.application.port.out.SandboxSession;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.BuildVerdict;
import com.kbi.sandbox.domain.model.BuildWork;
import com.kbi.sandbox.domain.model.MavenLog;
import com.kbi.sandbox.domain.model.MutationResult;
import com.kbi.sandbox.domain.model.PhaseResult;
import com.kbi.sandbox.domain.model.ReviewOrder;
import com.kbi.sandbox.domain.model.ReviewReport;
import com.kbi.sandbox.domain.model.RuleMutants;
import com.kbi.sandbox.domain.model.ScanResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Builds one project in a sandbox and judges it (PRD-009 FR-001 to FR-004), and reviews what built
 * when the factory asks for it (PRD-010).
 */
public final class BuildService {

  private final Sandbox sandbox;
  private final LibraryMirror mirror;
  private final BuildMetrics metrics;
  private final Clock clock;
  private final Limits limits;

  /**
   * How long a build and the review of what built may each take.
   *
   * @param build the longest build (PRD-009 NFR-001)
   * @param review the longest review (PRD-010 NFR-001)
   */
  public record Limits(Duration build, Duration review) {}

  /** A build or review that takes longer than its limit is stopped. */
  public BuildService(
      Sandbox sandbox, LibraryMirror mirror, BuildMetrics metrics, Clock clock, Limits limits) {
    this.sandbox = sandbox;
    this.mirror = mirror;
    this.metrics = metrics;
    this.clock = clock;
    this.limits = limits;
  }

  /** The verdict; an outage is one of them, so this does not fail. */
  public BuildVerdict build(BuildWork work) {
    Instant started = clock.instant();
    BuildVerdict verdict = verdict(work, started.plus(limits.build()));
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
        return judge(built, built.log(), limits.build());
      }
      PhaseResult tested = session.test(work.files(), left(deadline));
      String log = built.log() + tested.log();
      if (!tested.succeeded()) {
        return judge(tested, log, limits.build());
      }
      ReviewOrder order = work.review();
      return order == null ? BuildVerdict.passed(log) : review(session, work, order, log);
    }
  }

  /** The scans first: they are quick, and they do not run the project's code. */
  private BuildVerdict review(
      SandboxSession session, BuildWork work, ReviewOrder order, String log) {
    Instant deadline = clock.instant().plus(limits.review());
    ScanResult scanned = session.scan(work.files(), left(deadline));
    if (!scanned.phase().succeeded()) {
      // A scanner that does not finish says nothing about the code.
      return BuildVerdict.outage("The code could not be scanned", log + scanned.phase().log());
    }
    List<RuleMutants> rules = List.of();
    if (!order.rules().isEmpty()) {
      MutationResult mutated = session.mutate(work.files(), order.rules(), left(deadline));
      if (!mutated.phase().succeeded()) {
        return judge(mutated.phase(), log + mutated.phase().log(), limits.review());
      }
      rules = mutated.rules();
    }
    return BuildVerdict.reviewed(new ReviewReport(scanned.findings(), rules), log);
  }

  private Duration left(Instant deadline) {
    Duration left = Duration.between(clock.instant(), deadline);
    return left.isNegative() ? Duration.ZERO : left;
  }

  private BuildVerdict judge(PhaseResult failed, String log, Duration limit) {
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
