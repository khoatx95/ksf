package com.kbi.factory.adapter.in.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.factory.application.model.command.JobSettlementCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.command.StartRunCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.ClaimedJob;
import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.application.port.in.ApproveRunUseCase;
import com.kbi.factory.application.port.in.GetRunUseCase;
import com.kbi.factory.application.port.in.GetTaskUseCase;
import com.kbi.factory.application.port.in.RenewJobLeasesUseCase;
import com.kbi.factory.application.port.in.RunDueJobsUseCase;
import com.kbi.factory.application.port.in.StartRunUseCase;
import com.kbi.factory.application.port.in.StopRunUseCase;
import com.kbi.factory.application.port.in.SubmitRunWorkUseCase;
import com.kbi.factory.application.port.out.JobStore;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.domain.model.RunTransition;
import com.kbi.factory.support.Agent;
import com.kbi.factory.support.ApiTest;
import com.kbi.factory.support.Concurrently;
import com.kbi.factory.support.MutableClock;
import com.kbi.factory.support.MutableClockConfig;
import com.kbi.factory.support.ScriptedSteps;
import com.kbi.factory.support.ScriptedStepsConfig;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

/** The job queue on the real database: leases, retries, limits, stopping and fencing. */
@Import({MutableClockConfig.class, ScriptedStepsConfig.class})
class RunQueueIT extends ApiTest {

  private static final Duration LEASE = Duration.ofSeconds(60);

  @Autowired private StartRunUseCase start;
  @Autowired private GetTaskUseCase tasks;
  @Autowired private SubmitRunWorkUseCase submit;
  @Autowired private ApproveRunUseCase approve;
  @Autowired private StopRunUseCase stop;
  @Autowired private GetRunUseCase get;
  @Autowired private RunDueJobsUseCase jobs;
  @Autowired private RenewJobLeasesUseCase heartbeat;
  @Autowired private JobStore queue;
  @Autowired private RunStore runs;
  @Autowired private ScriptedSteps steps;
  @Autowired private MutableClock clock;

  private final Caller developer = new Caller(unique("dev"));
  private ProjectId project = new ProjectId(UUID.randomUUID());

  @BeforeEach
  void newProject() throws Exception {
    String id = projectWithTeam(unique("admin"), developer.subject());
    submitInput(developer.subject(), id);
    project = new ProjectId(UUID.fromString(id));
    // Jobs that earlier tests left behind run now, not in the middle of this test.
    jobs.runDueJobs();
  }

  private Agent agent() {
    return new Agent(tasks, submit);
  }

  private Run started() {
    return start.start(developer, new StartRunCommand(project, 1));
  }

  /** A run with a queued job. */
  private Run submitted() {
    Run run = started();
    return agent().work(developer, project, run.id());
  }

  private RunState state(Run run) {
    return get.get(developer, project, run.id()).state();
  }

  private long jobsOf(Run run, String status) {
    return database.count(
        "select count(*) from run_job where run_id = ? and job_status = ?",
        run.id().value(),
        status);
  }

  private long failures(Run run) {
    return database.count(
        "select coalesce(sum(failed_attempts), 0) from run_step where run_id = ?",
        run.id().value());
  }

  /** A worker that takes the run's job and never comes back. */
  private ClaimedJob deadWorker() {
    return queue.claim(clock.instant(), clock.instant().plus(LEASE)).orElseThrow();
  }

  private void failNext(Run run) {
    steps.next(
        run.id(),
        () -> {
          throw new IllegalStateException("step broke");
        });
  }

  @Test
  @Tag("JOB-001")
  @Tag("JOB-002")
  @Tag("JOB-004")
  void queuesOneJobWithTheStateChangeAndRunsItOnce() {
    Run run = submitted();
    assertThat(jobsOf(run, "QUEUED")).isEqualTo(1);

    jobs.runDueJobs();
    jobs.runDueJobs();

    assertThat(steps.executions(run.id())).isEqualTo(1);
    assertThat(state(run)).isEqualTo(RunState.WAITING_FOR_APPROVAL);
    assertThat(jobsOf(run, "DONE")).isEqualTo(1);
    assertThat(jobsOf(run, "QUEUED")).isZero();
  }

  @Test
  @Tag("TX-002")
  @Tag("TX-003")
  @Tag("TX-008")
  void writesNeitherStateNorJobWhenPartOfTheChangeFails() {
    Run run = started();
    Run working = agent().claim(developer, project, run.id()).run();
    Run running = working.on(RunEvent.SUBMIT, clock.instant());
    // Longer than the column: the insert of the event, the last one, fails.
    AuditEvent unwritable =
        new AuditEvent(
            UUID.randomUUID(),
            developer.subject(),
            project,
            AuditAction.RUN_WORK_SUBMITTED,
            "run/" + run.id().value(),
            clock.instant(),
            "t".repeat(33));

    assertThatThrownBy(() ->
            runs.apply(
                new RunChangeCommand(
                    running,
                    RunTransition.of(working, RunEvent.SUBMIT, running, developer.subject()),
                    unwritable,
                    FactoryStep.CHECK_SUBMISSION,
                    null,
                    null,
                    false)))
        .isInstanceOf(DataIntegrityViolationException.class);

    assertThat(state(run)).isEqualTo(RunState.AGENT_WORKING);
    assertThat(jobsOf(run, "QUEUED")).isZero();
  }

  @Test
  @Tag("JOB-007")
  @Tag("CONS-008")
  void givesDeadWorkerJobToAnotherAndAppliesItsEffectOnce() {
    final Run run = submitted();
    final ClaimedJob abandoned = deadWorker();
    assertThat(jobs.runDueJobs()).isZero();

    clock.advance(LEASE.plusSeconds(1));
    jobs.runDueJobs();

    assertThat(state(run)).isEqualTo(RunState.WAITING_FOR_APPROVAL);
    assertThat(failures(run)).isEqualTo(1);
    assertThat(jobsOf(run, "DONE")).isEqualTo(1);
    // The dead worker comes back: it no longer holds the job, so it changes nothing.
    Run current = get.get(developer, project, run.id());
    Run again = current.on(RunEvent.DESIGN_WRONG, clock.instant());
    RunChangeCommand late =
        new RunChangeCommand(
            again,
            RunTransition.of(current, RunEvent.DESIGN_WRONG, again, "system:orchestrator"),
            new AuditEvent(
                UUID.randomUUID(),
                "system:orchestrator",
                project,
                AuditAction.RUN_PAUSED,
                "run/" + run.id().value(),
                clock.instant(),
                ""),
            null,
            new JobSettlementCommand(abandoned, false),
            null,
            false);
    assertThatThrownBy(() -> runs.apply(late)).isInstanceOf(ConcurrentRunChangeException.class);
    assertThat(state(run)).isEqualTo(RunState.WAITING_FOR_APPROVAL);
  }

  @Test
  @Tag("JOB-003")
  void pausesTheRunWhenItsStepFailedThreeTimes() {
    Run run = submitted();
    for (int attempt = 0; attempt < 3; attempt++) {
      failNext(run);
      jobs.runDueJobs();
      clock.advance(Duration.ofSeconds(3));
    }

    assertThat(steps.executions(run.id())).isEqualTo(3);
    assertThat(state(run)).isEqualTo(RunState.PAUSED);
    assertThat(failures(run)).isEqualTo(3);
    assertThat(jobsOf(run, "FAILED")).isEqualTo(1);
    jobs.runDueJobs();
    assertThat(steps.executions(run.id())).isEqualTo(3);
  }

  @Test
  void pausesTheRunWhenItsWorkWasSentBackThreeTimes() {
    Run run = started();
    for (int round = 0; round < 3; round++) {
      agent().work(developer, project, run.id());
      steps.next(run.id(), StepOutcome::sentBack);
      jobs.runDueJobs();
    }

    assertThat(state(run)).isEqualTo(RunState.PAUSED);
    assertThat(failures(run)).isEqualTo(3);
  }

  @Test
  void pausesRunWhoseWorkersDieThreeTimes() {
    final Run run = submitted();
    deadWorker();
    for (int death = 0; death < 2; death++) {
      clock.advance(LEASE.plusSeconds(1));
      deadWorker();
    }
    clock.advance(LEASE.plusSeconds(1));
    jobs.runDueJobs();

    assertThat(steps.executions(run.id())).isZero();
    assertThat(state(run)).isEqualTo(RunState.PAUSED);
  }

  @Test
  void leavesQueuedJobOfStoppedRunUnexecuted() {
    Run run = submitted();

    stop.stop(developer, project, run.id());
    jobs.runDueJobs();

    assertThat(steps.executions(run.id())).isZero();
    assertThat(jobsOf(run, "CANCELLED")).isEqualTo(1);
    assertThat(state(run)).isEqualTo(RunState.STOPPED);
  }

  @Test
  void discardsResultOfStepWhoseRunWasStoppedMeanwhile() {
    Run run = submitted();
    steps.next(
        run.id(),
        () -> {
          stop.stop(developer, project, run.id());
          return StepOutcome.passed(RunEvent.NEEDS_APPROVAL);
        });

    jobs.runDueJobs();

    assertThat(state(run)).isEqualTo(RunState.STOPPED);
    assertThat(jobsOf(run, "CANCELLED")).isEqualTo(1);
  }

  @Test
  void stopsRunInEveryUnfinishedState() {
    Run paused = submitted();
    for (int attempt = 0; attempt < 3; attempt++) {
      failNext(paused);
      jobs.runDueJobs();
      clock.advance(Duration.ofSeconds(3));
    }
    Run approvable = submitted();
    jobs.runDueJobs();
    Run waiting = started();
    Run working = started();
    agent().claim(developer, project, working.id());
    Run running = submitted();
    assertThat(List.of(state(paused), state(approvable), state(running)))
        .containsExactly(RunState.PAUSED, RunState.WAITING_FOR_APPROVAL, RunState.FACTORY_RUNNING);

    for (Run run : List.of(waiting, working, running, approvable, paused)) {
      assertThat(stop.stop(developer, project, run.id()).state()).isEqualTo(RunState.STOPPED);
    }
  }

  @Test
  @Tag("JOB-005")
  @Tag("CON-006")
  void runsEachJobOnceWhenWorkersRunTogether() throws Exception {
    List<Run> queued = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      queued.add(submitted());
    }

    List<Callable<Integer>> workers = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      workers.add(jobs::runDueJobs);
    }
    Concurrently.run(workers);

    for (Run run : queued) {
      assertThat(steps.executions(run.id())).isEqualTo(1);
      assertThat(state(run)).isEqualTo(RunState.WAITING_FOR_APPROVAL);
    }
  }

  @Test
  void keepsLeaseOfLongStepUntilTheLongestStepMayRun() {
    List<Boolean> taken = new ArrayList<>();
    Run run = submitted();
    steps.next(
        run.id(),
        () -> {
          clock.advance(Duration.ofSeconds(50));
          heartbeat.renewLeases();
          clock.advance(Duration.ofSeconds(50));
          taken.add(queue.claim(clock.instant(), clock.instant()).isPresent());
          return StepOutcome.passed(RunEvent.NEEDS_APPROVAL);
        });

    jobs.runDueJobs();

    assertThat(taken).containsExactly(false);
    assertThat(state(run)).isEqualTo(RunState.WAITING_FOR_APPROVAL);
  }

  @Test
  @Tag("TENANT-008")
  @Tag("TENANT-07")
  void actsForEachJobInItsOwnProject() {
    Run run = submitted();

    jobs.runDueJobs();

    assertThat(
            database.count(
                "select count(*) from audit_event where target_resource = ? and project_id = ?"
                    + " and actor_subject = 'system:orchestrator'",
                "run/" + run.id().value(),
                project.value()))
        .isEqualTo(1);
    assertThat(
            database.count(
                "select count(*) from audit_event where target_resource = ? and project_id <> ?",
                "run/" + run.id().value(),
                project.value()))
        .isZero();
    RunId id = run.id();
    assertThat(runs.find(new ProjectId(UUID.randomUUID()), id)).isEmpty();
  }

  @Test
  void approvalQueuesTheDeliveryWhichCompletesTheRun() {
    Run run = submitted();
    jobs.runDueJobs();

    approve.approve(developer, project, run.id());
    jobs.runDueJobs();

    assertThat(state(run)).isEqualTo(RunState.COMPLETED);
    assertThat(jobsOf(run, "DONE")).isEqualTo(2);
  }
}
