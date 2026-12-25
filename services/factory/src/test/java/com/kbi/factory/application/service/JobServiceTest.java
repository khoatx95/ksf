package com.kbi.factory.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.application.model.command.ClaimRenewalCommand;
import com.kbi.factory.application.model.command.NewRunCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.result.ClaimedJob;
import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.application.port.out.ClaimStore;
import com.kbi.factory.application.port.out.JobStore;
import com.kbi.factory.application.port.out.RunMetrics;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.application.port.out.StepExecutor;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.JobSettings;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.domain.model.RunTransition;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** How the worker counts attempts and settles jobs. */
class JobServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");

  private final FakeQueue queue = new FakeQueue();
  private final Queue<Supplier<StepOutcome>> script = new ArrayDeque<>();
  private final List<AuditEvent> published = new ArrayList<>();
  private final JobService service = service(script::remove);

  private JobService service(Supplier<Supplier<StepOutcome>> steps) {
    StepExecutor executor = (run, step) -> steps.get().get();
    return new JobService(
        new RunPorts(queue, queue, queue, new InMemoryStorage(), queue),
        executor,
        run -> StepOutcome.passed(RunEvent.NEEDS_AGENT),
        run -> StepOutcome.passed(RunEvent.COMPLETE),
        new AuditPorts(published::add, () -> "trace", Clock.fixed(NOW, ZoneOffset.UTC)),
        new JobSettings(3, Duration.ofSeconds(60), Duration.ofMinutes(20), Duration.ofSeconds(2)));
  }

  @Test
  void appliesPassedStepAndEndsItsJob() {
    queue.enqueue(false);
    script.add(() -> StepOutcome.passed(RunEvent.NEEDS_APPROVAL));

    assertThat(service.runDueJobs()).isEqualTo(1);

    RunChangeCommand change = queue.applied.get(0);
    assertThat(change.after().state()).isEqualTo(RunState.WAITING_FOR_APPROVAL);
    assertThat(failedSettlement(0)).isFalse();
    assertThat(published).extracting(AuditEvent::action).containsExactly(AuditAction.RUN_ADVANCED);
    assertThat(published).extracting(AuditEvent::actor).containsExactly("system:orchestrator");
  }

  @Test
  void queuesFailedStepAgainUntilTheLastAttemptPausesTheRun() {
    queue.enqueue(false);
    script.add(() -> {
      throw new IllegalStateException("broken");
    });
    service.runDueJobs();

    assertThat(queue.retries).containsExactly(NOW.plusSeconds(2));
    assertThat(queue.applied).isEmpty();
    assertThat(queue.retried).isEqualTo(1);

    queue.failed = 2;
    queue.enqueue(false);
    script.add(() -> {
      throw new IllegalStateException("still broken");
    });
    service.runDueJobs();

    assertThat(queue.applied.get(0).after().state()).isEqualTo(RunState.PAUSED);
    assertThat(failedSettlement(0)).isTrue();
    assertThat(published).extracting(AuditEvent::action).containsExactly(AuditAction.RUN_PAUSED);
    assertThat(queue.paused).isEqualTo(1);
  }

  @Test
  void countsWorkSentBackToTheAgentAndPausesAtTheLimit() {
    queue.enqueue(false);
    script.add(StepOutcome::sentBack);
    service.runDueJobs();

    assertThat(queue.applied.get(0).after().state()).isEqualTo(RunState.WAITING_FOR_AGENT);
    assertThat(failedSettlement(0)).isTrue();

    queue.failed = 2;
    queue.enqueue(false);
    script.add(StepOutcome::sentBack);
    service.runDueJobs();

    assertThat(queue.applied.get(1).after().state()).isEqualTo(RunState.PAUSED);
  }

  @Test
  void looksAgainLaterAtWaitingStepWithoutCountingAnything() {
    queue.enqueue(false);
    script.add(() -> StepOutcome.waiting(Duration.ofSeconds(5)));

    service.runDueJobs();

    assertThat(queue.deferred).containsExactly(NOW.plusSeconds(5));
    assertThat(queue.applied).isEmpty();
    assertThat(queue.retried).isZero();
  }

  @Test
  void pausesWithoutRunningStepWhoseAttemptsAreUsedUp() {
    queue.failed = 3;
    queue.enqueue(true);

    service.runDueJobs();

    assertThat(queue.applied.get(0).after().state()).isEqualTo(RunState.PAUSED);
    assertThat(failedSettlement(0)).isFalse();
    assertThat(queue.retried).isEqualTo(1);
  }

  @Test
  void leavesStoppedRunAloneAndDiscardsResultThatLostItsJob() {
    queue.enqueue(false);
    queue.run = queue.run.on(RunEvent.STOP, NOW);
    assertThat(service.runDueJobs()).isEqualTo(1);
    assertThat(queue.applied).isEmpty();

    queue.run = queue.running();
    queue.enqueue(false);
    queue.lost = true;
    script.add(() -> StepOutcome.passed(RunEvent.COMPLETE));
    service.runDueJobs();

    assertThat(published).isEmpty();
  }

  @Test
  void renewsOnlyTheLeasesOfStepsWithinTheLongestDuration() {
    service.renewLeases();

    assertThat(queue.renewals)
        .containsExactly(NOW.minus(Duration.ofMinutes(20)), NOW.plusSeconds(60));
  }

  /** Whether the job of the applied change ended as a failed attempt. */
  private boolean failedSettlement(int change) {
    return Objects.requireNonNull(queue.applied.get(change).settlement()).failed();
  }

  /** One run and its queue, as far as the worker sees them. */
  private static final class FakeQueue implements RunStore, ClaimStore, JobStore, RunMetrics {

    private Run run = running();
    private final Queue<ClaimedJob> due = new ArrayDeque<>();
    private final List<RunChangeCommand> applied = new ArrayList<>();
    private final List<Instant> retries = new ArrayList<>();
    private final List<Instant> deferred = new ArrayList<>();
    private final List<Instant> renewals = new ArrayList<>();
    private int failed;
    private int retried;
    private int paused;
    private boolean lost;

    Run running() {
      return Run.created(RunId.random(), ProjectId.random(), 1, "dev", NOW)
          .on(RunEvent.START, NOW)
          .on(RunEvent.CLAIM, NOW)
          .on(RunEvent.SUBMIT, NOW);
    }

    void enqueue(boolean abandoned) {
      due.add(
          new ClaimedJob(
              UUID.randomUUID(),
              run.projectId(),
              run.id(),
              FactoryStep.CHECK_SUBMISSION,
              UUID.randomUUID(),
              abandoned));
    }

    @Override
    public Optional<ClaimedJob> claim(Instant now, Instant leasedUntil) {
      return Optional.ofNullable(due.poll());
    }

    @Override
    public void defer(ClaimedJob job, Instant now, Instant availableAt) {
      deferred.add(availableAt);
    }

    @Override
    public void retry(ClaimedJob job, Instant now, Instant availableAt) {
      retries.add(availableAt);
    }

    @Override
    public int failedAttempts(RunId runId, FactoryStep step) {
      return failed;
    }

    @Override
    public void renewLeases(Instant claimedAfter, Instant leasedUntil) {
      renewals.add(claimedAfter);
      renewals.add(leasedUntil);
    }

    @Override
    public Optional<Run> find(ProjectId projectId, RunId runId) {
      return Optional.of(run);
    }

    @Override
    public Optional<RunClaim> find(RunId runId) {
      return Optional.empty();
    }

    @Override
    public void apply(RunChangeCommand change) {
      if (lost) {
        throw new ConcurrentRunChangeException();
      }
      applied.add(change);
    }

    @Override
    public Run create(NewRunCommand command, AuditEvent event) {
      throw new UnsupportedOperationException("the worker starts no run");
    }

    @Override
    public List<Run> list(ProjectId projectId, int beforeNumber, int limit) {
      return List.of();
    }

    @Override
    public List<RunTransition> history(RunId runId, long afterNumber, int limit) {
      return List.of();
    }

    @Override
    public Optional<RunTransition> latest(RunId runId, RunEvent event) {
      return Optional.empty();
    }

    @Override
    public void runStarted() {
      throw new UnsupportedOperationException("the worker starts no run");
    }

    @Override
    public void jobRetried() {
      retried++;
    }

    @Override
    public void runPaused() {
      paused++;
    }

    @Override
    public void claimExpired() {
      throw new UnsupportedOperationException("The worker expires no claim");
    }

    @Override
    public Optional<Run> oldestWaiting(ProjectId projectId) {
      return Optional.empty();
    }

    @Override
    public Optional<RunClaim> findById(ProjectId projectId, ClaimId claimId) {
      return Optional.empty();
    }

    @Override
    public void renew(ClaimRenewalCommand renewal) {
      throw new UnsupportedOperationException("The worker renews no claim");
    }

    @Override
    public boolean maySendLate(RunId runId, ClaimId claimId, String holder) {
      return false;
    }

    @Override
    public List<RunClaim> expired(Instant now, int limit) {
      return List.of();
    }
  }
}
