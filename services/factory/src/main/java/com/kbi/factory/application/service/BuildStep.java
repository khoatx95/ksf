package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.application.service.ports.BuildPorts;
import com.kbi.factory.application.service.ports.BuildSettings;
import com.kbi.factory.domain.model.BuildResult;
import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Has the latest code version built and judges the run by the result (PRD-009). The step only
 * queues the build and looks for its result, so a long build holds no job worker. A build that the
 * runner lost, or could not take, is an outage: it is tried again without using up an attempt of
 * the agent, and after the limit of outages a person has to look (FR-006).
 */
public final class BuildStep implements CodeBuilding {

  private final BuildPorts ports;
  private final BuildSettings settings;
  private final Clock clock;

  /** Wires the step to its ports. */
  public BuildStep(BuildPorts ports, BuildSettings settings, Clock clock) {
    this.ports = ports;
    this.settings = settings;
    this.clock = clock;
  }

  @Override
  public StepOutcome build(Run run) {
    int version = ports.code().latestVersion(run.id());
    Instant now = clock.instant();
    Optional<CodeBuild> latest =
        ports.builds().latest(run.id()).filter(build -> build.codeVersion() == version);
    if (latest.isEmpty()) {
      return queue(run, version, now);
    }
    return judge(run, latest.get(), now);
  }

  private StepOutcome judge(Run run, CodeBuild build, Instant now) {
    int version = build.codeVersion();
    return switch (build.status()) {
      case QUEUED, CLAIMED -> watch(build, now);
      case PASSED -> settings.review() ? reviewed(run, build, now) : completed();
      case FAILED -> StepOutcome.sentBack();
      case LIBRARY_MISSING -> StepOutcome.needsPerson();
      case OUTAGE ->
          ports.builds().outages(run.id(), version) >= settings.outageLimit()
              ? StepOutcome.needsPerson()
              : queue(run, version, now.plus(settings.retryDelay()));
    };
  }

  /**
   * A passing build goes on only with a review that blocks nothing (PRD-010 FR-002): to a person's
   * approval where code is approved (PRD-011), and otherwise to the end. One that was built without
   * review, before reviews were turned on, is built again.
   */
  private StepOutcome reviewed(Run run, CodeBuild build, Instant now) {
    return ports
        .builds()
        .review(build.id())
        .map(review -> judged(run, review))
        .orElseGet(() -> queue(run, build.codeVersion(), now));
  }

  private StepOutcome judged(Run run, CodeReview review) {
    if (review.blocks(ports.builds().clearedAlarms(run.id()))) {
      return StepOutcome.sentBack();
    }
    return settings.approval() ? StepOutcome.passed(RunEvent.NEEDS_APPROVAL) : completed();
  }

  private static StepOutcome completed() {
    return StepOutcome.passed(RunEvent.COMPLETE);
  }

  private StepOutcome queue(Run run, int version, Instant availableAt) {
    ports.builds().add(CodeBuild.queued(run, version, availableAt));
    return StepOutcome.waiting(settings.pollDelay());
  }

  /** Waits for the build, and ends it as an outage when the runner does not have it any more. */
  private StepOutcome watch(CodeBuild build, Instant now) {
    if (isLost(build, now)
        && ports
            .queue()
            .finish(
                build.id(), BuildResult.outage("The sandbox runner did not answer"), null, now)) {
      ports.metrics().outage();
    }
    return StepOutcome.waiting(settings.pollDelay());
  }

  private boolean isLost(CodeBuild build, Instant now) {
    Instant silent = now.minus(settings.lostAfter());
    if (build.status() == BuildStatus.QUEUED) {
      // A busy runner leaves builds waiting; only one that asks for nothing is gone.
      return build.times().availableAt().isBefore(silent)
          && ports.builds().runnerSeen().map(seen -> seen.isBefore(silent)).orElse(true);
    }
    Instant claimed = Optional.ofNullable(build.times().claimedAt()).orElse(now);
    Instant held = Optional.ofNullable(build.times().heartbeatAt()).orElse(claimed);
    return held.isBefore(silent) || claimed.plus(settings.longestBuild()).isBefore(now);
  }
}
