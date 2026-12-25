package com.kbi.factory.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.application.service.ports.BuildPorts;
import com.kbi.factory.application.service.ports.BuildSettings;
import com.kbi.factory.domain.model.BuildResult;
import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.Finding;
import com.kbi.factory.domain.model.FindingKind;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RuleScore;
import com.kbi.factory.domain.model.RuleStatus;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.Severity;
import com.kbi.factory.support.InMemoryBuilds;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** How the build step judges a run (PRD-009). */
class BuildStepTest {

  private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
  private static final Duration POLL = Duration.ofSeconds(2);
  private static final Duration RETRY = Duration.ofSeconds(30);
  private static final Finding SECRET =
      new Finding(FindingKind.SECRET, "aws", Severity.HIGH, "a", 1, "A secret");

  private final InMemoryBuilds builds = new InMemoryBuilds();
  private final Run run = Run.created(RunId.random(), ProjectId.random(), 1, "dev", NOW);

  private Instant now = NOW;
  private boolean review;
  private boolean approval;

  private BuildStep step() {
    return new BuildStep(
        new BuildPorts(builds, builds, builds, builds, builds),
        new BuildSettings(
            POLL, Duration.ofSeconds(60), Duration.ofMinutes(20), 3, RETRY, review, approval),
        Clock.fixed(now, ZoneOffset.UTC));
  }

  @Test
  void queuesTheLatestVersionOnceAndWaits() {
    assertThat(step().build(run)).isEqualTo(StepOutcome.waiting(POLL));
    assertThat(step().build(run)).isEqualTo(StepOutcome.waiting(POLL));

    assertThat(builds.all()).singleElement().extracting(CodeBuild::codeVersion).isEqualTo(1);
  }

  @Test
  void completesThePassedRunAndSendsTheFailedOneBack() {
    step().build(run);
    end(BuildStatus.PASSED);
    assertThat(step().build(run)).isEqualTo(StepOutcome.passed(RunEvent.COMPLETE));

    builds.version = 2;
    step().build(run);
    end(BuildStatus.FAILED);
    assertThat(step().build(run)).isEqualTo(StepOutcome.sentBack());
  }

  @Test
  void asksPersonAboutMissingLibraryWithoutUsingAnAttempt() {
    step().build(run);
    end(BuildStatus.LIBRARY_MISSING);

    assertThat(step().build(run)).isEqualTo(StepOutcome.needsPerson());
  }

  /** PRD-009 AC-005. */
  @Test
  void triesAgainAfterAnOutageAndAsksPersonAfterTheThird() {
    step().build(run);
    for (int outage = 1; outage < 3; outage++) {
      end(BuildStatus.OUTAGE);
      assertThat(step().build(run)).isEqualTo(StepOutcome.waiting(POLL));
      assertThat(builds.latest().times().availableAt()).isEqualTo(now.plus(RETRY));
    }
    end(BuildStatus.OUTAGE);

    assertThat(step().build(run)).isEqualTo(StepOutcome.needsPerson());
    assertThat(builds.all()).hasSize(3);
  }

  @Test
  void countsBuildOfSilentRunnerAsOutage() {
    step().build(run);
    builds.seen(List.of(), NOW);
    now = NOW.plusSeconds(61);
    assertThat(step().build(run)).isEqualTo(StepOutcome.waiting(POLL));
    assertThat(builds.latest().status()).isEqualTo(BuildStatus.OUTAGE);
    assertThat(builds.outagesCounted).isEqualTo(1);
  }

  @Test
  void leavesQueuedBuildForBusyRunnerThatStillAsks() {
    step().build(run);
    now = NOW.plusSeconds(600);
    builds.seen(List.of(), now.minusSeconds(2));

    step().build(run);

    assertThat(builds.latest().status()).isEqualTo(BuildStatus.QUEUED);
  }

  @Test
  void countsBuildTheRunnerDroppedAsOutage() {
    step().build(run);
    builds.claimNext(NOW);
    now = NOW.plusSeconds(61);

    step().build(run);

    assertThat(builds.latest().status()).isEqualTo(BuildStatus.OUTAGE);
  }

  @Test
  void countsBuildThatOutlastsEveryLimitAsOutageThoughTheRunnerStillHoldsIt() {
    step().build(run);
    builds.claimNext(NOW);
    now = NOW.plus(Duration.ofMinutes(21));
    builds.seen(List.of(builds.latest().id()), now);

    step().build(run);

    assertThat(builds.latest().status()).isEqualTo(BuildStatus.OUTAGE);
  }

  /** PRD-010 FR-002. */
  @Test
  void sendsBackThePassingBuildWhoseReviewBlocks() {
    review = true;
    step().build(run);
    end(BuildStatus.PASSED, review(List.of(), RuleStatus.WEAK));
    assertThat(step().build(run)).isEqualTo(StepOutcome.sentBack());

    builds.version = 2;
    step().build(run);
    end(BuildStatus.PASSED, review(List.of(SECRET), RuleStatus.TESTED));
    assertThat(step().build(run)).isEqualTo(StepOutcome.sentBack());

    builds.version = 3;
    step().build(run);
    end(BuildStatus.PASSED, review(List.of(), RuleStatus.TESTED));
    assertThat(step().build(run)).isEqualTo(StepOutcome.passed(RunEvent.COMPLETE));
  }

  @Test
  void buildsAgainThePassOfBeforeReviewsWereTurnedOn() {
    step().build(run);
    end(BuildStatus.PASSED);
    review = true;

    assertThat(step().build(run)).isEqualTo(StepOutcome.waiting(POLL));

    assertThat(builds.all()).hasSize(2);
    assertThat(builds.latest().status()).isEqualTo(BuildStatus.QUEUED);
  }

  private CodeReview review(List<Finding> findings, RuleStatus rule) {
    return new CodeReview(
        builds.latest().id(),
        run.projectId(),
        run.id(),
        builds.version,
        new ContentDigest("0".repeat(64)),
        findings,
        List.of(new RuleScore("BR-001", rule, 1, 1)),
        List.of("app.OrderTest#gone"),
        now);
  }

  private void end(BuildStatus status) {
    end(status, null);
  }

  private void end(BuildStatus status, @Nullable CodeReview found) {
    builds.claimNext(now.plus(RETRY));
    builds.finish(
        builds.latest().id(), new BuildResult(status, List.of(), List.of(), ""), found, now);
  }
}
