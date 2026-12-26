package com.kbi.etl.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.etl.adapter.in.scheduling.WorkerPool;
import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.result.StepContext;
import com.kbi.etl.application.model.result.StepResult;
import com.kbi.etl.application.port.out.JobRunner;
import com.kbi.etl.application.port.out.ScheduleCalendar;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.RunPorts;
import com.kbi.etl.application.service.ports.WorkerSettings;
import com.kbi.etl.bootstrap.EtlApplication;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Cursor;
import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Role;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunEvent;
import com.kbi.etl.domain.model.RunProgress;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.RunTransition;
import com.kbi.etl.domain.model.RunTrigger;
import com.kbi.etl.support.Concurrently;
import com.kbi.etl.support.Database;
import com.kbi.etl.support.Infrastructure;
import com.kbi.etl.support.MutableClock;
import com.kbi.etl.support.MutableClockConfig;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The orchestrator on the real database, with a clock and workers that the tests control. */
@SpringBootTest(classes = EtlApplication.class)
@Import(MutableClockConfig.class)
class OrchestratorIT {

  private static final Database DATABASE = Database.fresh();
  private static final Duration LEASE = Duration.ofSeconds(60);
  private static final Caller OPERATOR = new Caller("operator-1", Set.of(Role.OPERATOR));

  @Autowired private RunPorts ports;
  @Autowired private AuditPorts audit;
  @Autowired private MutableClock clock;

  private RunPlanner planner;
  private RunService runs;

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    Infrastructure.register(registry);
    DATABASE.register(registry);
  }

  @AfterAll
  static void stop() {
    DATABASE.stop();
  }

  @BeforeEach
  void wire() {
    planner = new RunPlanner(ports, clock, 3);
    runs = new RunService(ports, audit);
  }

  @AfterEach
  void endLiveRuns() {
    // Workers take any queued run, so none is left for the next test.
    DATABASE.execute(
        "update job_run set run_state = 'STOPPED', lease_token = null"
            + " where run_state in ('QUEUED', 'RUNNING')");
    DATABASE.execute("update job_version set is_enabled = false");
  }

  private record Runner(Function<StepContext, StepResult> step) implements JobRunner {
    @Override
    public JobKind kind() {
      return JobKind.PROBE;
    }

    @Override
    public StepResult run(StepContext context) {
      return step.apply(context);
    }
  }

  private RunWorker worker(String name, Function<StepContext, StepResult> step) {
    return new RunWorker(
        ports,
        List.of(new Runner(step)),
        clock,
        new WorkerSettings(name, LEASE, Duration.ofMinutes(30), 3, Duration.ofMillis(1)));
  }

  private JobName job(String prefix, @Nullable String schedule, JobName... dependsOn) {
    JobName name =
        new JobName(prefix + "-x" + UUID.randomUUID().toString().substring(0, 12).replace("-", ""));
    ports
        .jobs()
        .save(
            new JobDefinition(name, 1, JobKind.PROBE, schedule, List.of(dependsOn), Map.of(), true),
            new AuditEvent(
                UUID.randomUUID(),
                "tester",
                AuditAction.JOB_SAVED,
                "job/" + name.value() + "/1",
                clock.instant(),
                "trace"));
    return name;
  }

  private Run only(JobName job) {
    List<Run> found = ports.runs().list(job, 10, null);
    assertThat(found).hasSize(1);
    return found.getFirst();
  }

  private List<RunEvent> events(Run run) {
    return ports.runs().history(run.id()).stream().map(RunTransition::event).toList();
  }

  @Test
  @DisplayName("AC-001: a job scheduled each minute starts within 60 seconds of its time")
  @Tag("JOB-001")
  void startsScheduledJobInTime() {
    JobName job = job("minutely", "* * * * *");
    planner.plan();
    assertThat(ports.runs().list(job, 10, null)).isEmpty();

    // The longest wait that the default intervals leave: 5 s to plan and 1 s to poll.
    clock.advance(Duration.ofMinutes(1));
    planner.plan();
    clock.advance(Duration.ofSeconds(6));
    assertThat(worker("w", context -> StepResult.done("page-1")).workOnNext()).isTrue();

    Run run = only(job);
    assertThat(run.state()).isEqualTo(RunState.COMPLETED);
    assertThat(run.trigger()).isEqualTo(RunTrigger.SCHEDULE);
    assertThat(Duration.between(run.scheduledFor(), run.createdAt()))
        .isBetween(Duration.ZERO, Duration.ofSeconds(61));
    assertThat(Duration.between(run.createdAt(), run.startedAt()))
        .isLessThan(Duration.ofSeconds(20));
    assertThat(ports.cursors().find(job).map(Cursor::position)).contains("page-1");
  }

  @Test
  @DisplayName("AC-002: after a 3-hour outage an hourly job gets one run; a second is refused")
  @Tag("JOB-005")
  void catchesUpWithOneRun() throws Exception {
    final JobName job = job("hourly", "0 * * * *");
    planner.plan();
    clock.advance(Duration.ofHours(3));
    Concurrently.run(
        Collections.nCopies(
            4,
            () -> {
              new RunPlanner(ports, clock, 3).plan();
              return true;
            }));
    planner.plan();

    final Run run = only(job);
    assertThatThrownBy(() -> runs.start(OPERATOR, job, null))
        .isInstanceOfSatisfying(
            ConflictException.class, e -> assertThat(e.code()).isEqualTo("RUN_LIVE"));
    worker("w", context -> StepResult.done(null)).workOnNext();
    planner.plan();
    assertThat(only(job).id()).isEqualTo(run.id());
  }

  @Test
  @DisplayName("FR-002: a time that passes during a run is answered after it")
  void answersTimesMissedDuringRun() {
    final JobName job = job("hourly", "0 * * * *");
    planner.plan();
    clock.advance(Duration.ofHours(1));
    planner.plan();
    clock.advance(Duration.ofHours(2));
    planner.plan();
    only(job);
    RunWorker worker = worker("w", context -> StepResult.done(null));
    worker.workOnNext();
    planner.plan();
    assertThat(ports.runs().list(job, 10, null)).hasSize(2);
  }

  @Test
  @DisplayName("AC-003: a worker killed in step 2 leaves each step applied once")
  @Tag("JOB-004")
  @Tag("JOB-007")
  void anotherWorkerContinues() throws Exception {
    JobName job = job("steps", null);
    final Run run = runs.start(OPERATOR, job, null);
    CountDownLatch inStepTwo = new CountDownLatch(1);
    CountDownLatch wakeUp = new CountDownLatch(1);
    List<String> taken = Collections.synchronizedList(new ArrayList<>());
    RunWorker dead =
        worker(
            "dead",
            context -> {
              taken.add("dead-" + context.step());
              if (context.step() == 2) {
                inStepTwo.countDown();
                awaitQuietly(wakeUp);
                return StepResult.done("from-dead");
              }
              return StepResult.next("one");
            });
    final Thread thread = Thread.ofPlatform().start(dead::workOnNext);
    assertThat(inStepTwo.await(10, TimeUnit.SECONDS)).isTrue();

    planner.plan();
    assertThat(only(job).state()).isEqualTo(RunState.RUNNING);
    clock.advance(LEASE.plusSeconds(6));
    planner.plan();
    assertThat(only(job).state()).isEqualTo(RunState.QUEUED);
    worker(
            "next",
            context -> {
              taken.add("next-" + context.step() + "-" + context.checkpoint());
              return StepResult.done("from-next");
            })
        .workOnNext();
    // The first worker was only slow: what it still brings is refused.
    wakeUp.countDown();
    thread.join(10_000);

    assertThat(taken).containsExactly("dead-1", "dead-2", "next-2-one");
    Run ended = only(job);
    assertThat(ended.state()).isEqualTo(RunState.COMPLETED);
    assertThat(ended.progress().committedSteps()).isEqualTo(2);
    assertThat(ports.cursors().find(job).map(Cursor::position)).contains("from-next");
    assertThat(events(run))
        .containsExactly(RunEvent.START, RunEvent.WORKER_LOST, RunEvent.START, RunEvent.COMPLETE);
  }

  private static void awaitQuietly(CountDownLatch latch) {
    try {
      latch.await(20, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  @Test
  void heartbeatsKeepTheRunOfSlowStep() throws Exception {
    JobName job = job("slow", null);
    runs.start(OPERATOR, job, null);
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch finish = new CountDownLatch(1);
    RunWorker worker =
        worker(
            "slow",
            context -> {
              started.countDown();
              awaitQuietly(finish);
              return StepResult.done(null);
            });
    final Thread thread = Thread.ofPlatform().start(worker::workOnNext);
    assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
    for (int i = 0; i < 3; i++) {
      clock.advance(Duration.ofSeconds(50));
      worker.renewLeases();
      planner.plan();
    }
    assertThat(only(job).state()).isEqualTo(RunState.RUNNING);

    // Beyond the longest step, heartbeats no longer help.
    clock.advance(Duration.ofMinutes(31));
    worker.renewLeases();
    planner.plan();
    assertThat(only(job).state()).isEqualTo(RunState.QUEUED);
    finish.countDown();
    thread.join(10_000);
    assertThat(only(job).state()).isEqualTo(RunState.QUEUED);
  }

  @Test
  void stoppingServiceHandsItsRunBack() throws Exception {
    JobName job = job("deploy", null);
    runs.start(OPERATOR, job, null);
    CountDownLatch started = new CountDownLatch(1);
    RunWorker worker =
        worker(
            "stopping",
            context -> {
              started.countDown();
              awaitQuietly(new CountDownLatch(1));
              return StepResult.done(null);
            });
    Thread thread = Thread.ofPlatform().start(worker::workOnNext);
    assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
    thread.interrupt();
    thread.join(10_000);

    Run run = only(job);
    assertThat(run.state()).isEqualTo(RunState.QUEUED);
    assertThat(run.progress().attempts()).isZero();
  }

  @Test
  @DisplayName("AC-004: three failures end the run and leave the cursor where it was")
  @Tag("JOB-003")
  void failsAfterThreeAttempts() {
    JobName job = job("failing", null);
    new JobService(ports, audit).reset(OPERATOR, job, "page-7");
    final Run run = runs.start(OPERATOR, job, null);
    AtomicInteger attempts = new AtomicInteger();
    worker(
            "w",
            context -> {
              if (context.step() == 1) {
                return StepResult.next("one");
              }
              attempts.incrementAndGet();
              throw new StepFailedException("The source answers 500", null);
            })
        .workOnNext();

    assertThat(attempts).hasValue(3);
    Run failed = only(job);
    assertThat(failed.state()).isEqualTo(RunState.FAILED);
    assertThat(failed.progress()).isEqualTo(new RunProgress(1, "one", 3, "The source answers 500"));
    assertThat(ports.cursors().find(job).map(Cursor::position)).contains("page-7");

    // A restart continues after the committed step with new attempts.
    runs.change(OPERATOR, run.id(), RunEvent.RESTART);
    List<Integer> steps = new ArrayList<>();
    worker(
            "w",
            context -> {
              steps.add(context.step());
              return StepResult.done("page-8");
            })
        .workOnNext();
    assertThat(steps).containsExactly(2);
    assertThat(ports.cursors().find(job).map(Cursor::position)).contains("page-8");
  }

  @Test
  void hidesTheMessageOfUnexpectedFailures() {
    JobName job = job("leaky", null);
    runs.start(OPERATOR, job, null);
    worker(
            "w",
            context -> {
              throw new IllegalStateException("password=hunter2");
            })
        .workOnNext();
    assertThat(only(job).progress().failure())
        .isEqualTo("Unexpected failure: IllegalStateException");
  }

  @Test
  void stepThatKillsItsWorkersEnds() {
    JobName job = job("killer", null);
    Run run = runs.start(OPERATOR, job, null);
    for (int i = 0; i < 3; i++) {
      assertThat(only(job).state()).isEqualTo(RunState.QUEUED);
      Instant now = clock.instant();
      assertThat(ports.queue().claim(Set.of(JobKind.PROBE), "gone", now, now.plus(LEASE)))
          .isPresent();
      clock.advance(LEASE.plusSeconds(1));
      planner.plan();
    }
    assertThat(only(job).state()).isEqualTo(RunState.FAILED);
    runs.change(OPERATOR, run.id(), RunEvent.ABANDON);
    assertThat(only(job).state()).isEqualTo(RunState.STOPPED);
  }

  @Test
  @DisplayName("AC-005: a backfill leaves the live cursor; a reset is in the audit trail")
  void backfillKeepsTheCursor() {
    JobName job = job("backfill", null);
    new JobService(ports, audit).reset(OPERATOR, job, "today");
    DateRange lastMonth = new DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
    runs.start(OPERATOR, job, lastMonth);
    List<DateRange> ranges = new ArrayList<>();
    worker(
            "w",
            context -> {
              ranges.add(Objects.requireNonNull(context.run().range()));
              return StepResult.done("november");
            })
        .workOnNext();

    assertThat(ranges).containsExactly(lastMonth);
    assertThat(only(job).state()).isEqualTo(RunState.COMPLETED);
    assertThat(only(job).range()).isEqualTo(lastMonth);
    assertThat(ports.cursors().find(job).map(Cursor::position)).contains("today");
    assertThat(
            DATABASE.count(
                "select count(*) from audit_event where action_name = 'CURSOR_RESET'"
                    + " and actor_subject = 'operator-1' and target_resource = ?",
                "job/" + job.value() + "/cursor"))
        .isEqualTo(1);
  }

  @Test
  @DisplayName("AC-006: a transform waits for both runs and does not start when one fails")
  void waitsForEveryDependency() {
    JobName first = job("first", null);
    JobName second = job("second", null);
    final JobName transform = job("transform", null, first, second);
    RunWorker good = worker("w", context -> StepResult.done(null));
    final RunWorker bad =
        worker(
            "w",
            context -> {
              throw new StepFailedException("no", null);
            });

    runs.start(OPERATOR, first, null);
    good.workOnNext();
    planner.plan();
    assertThat(ports.runs().list(transform, 10, null)).isEmpty();
    final Run failed = runs.start(OPERATOR, second, null);
    bad.workOnNext();
    planner.plan();
    assertThat(ports.runs().list(transform, 10, null)).isEmpty();
    assertThatThrownBy(() -> runs.start(OPERATOR, transform, null))
        .isInstanceOfSatisfying(
            ConflictException.class, e -> assertThat(e.code()).isEqualTo("DEPENDENCY_NOT_READY"));

    runs.change(OPERATOR, failed.id(), RunEvent.RESTART);
    good.workOnNext();
    planner.plan();
    assertThat(only(transform).trigger()).isEqualTo(RunTrigger.DEPENDENCY);
    assertThat(
            DATABASE.count(
                "select count(*) from job_run_input where run_id = ?", only(transform).id()))
        .isEqualTo(2);
    good.workOnNext();
    // The same inputs do not start it again.
    planner.plan();
    only(transform);
  }

  @Test
  void stoppedRunKeepsNothingMore() {
    JobName job = job("stopped", null);
    Run run = runs.start(OPERATOR, job, null);
    List<Integer> steps = new ArrayList<>();
    worker(
            "w",
            context -> {
              steps.add(context.step());
              runs.change(OPERATOR, run.id(), RunEvent.STOP);
              return StepResult.next("one");
            })
        .workOnNext();
    assertThat(steps).containsExactly(1);
    Run stopped = only(job);
    assertThat(stopped.state()).isEqualTo(RunState.STOPPED);
    assertThat(stopped.progress().committedSteps()).isZero();
  }

  @Test
  void olderRunCannotMoveTheCursorBack() {
    JobName job = job("older", null);
    final Run old = runs.start(OPERATOR, job, null);
    worker(
            "w",
            context -> {
              throw new StepFailedException("no", null);
            })
        .workOnNext();
    clock.advance(Duration.ofSeconds(1));
    runs.start(OPERATOR, job, null);
    worker("w", context -> StepResult.done("new")).workOnNext();
    assertThatThrownBy(() -> runs.change(OPERATOR, old.id(), RunEvent.RESTART))
        .isInstanceOfSatisfying(
            ConflictException.class, e -> assertThat(e.code()).isEqualTo("NEWER_RUN"));
  }

  @Test
  @Tag("JOB-002")
  void disabledJobMissesItsTimes() {
    JobName job = job("disabled", "0 * * * *");
    planner.plan();
    DATABASE.execute(
        "update job_version set is_enabled = false where job_name = '" + job.value() + "'");
    clock.advance(Duration.ofHours(2));
    planner.plan();
    DATABASE.execute(
        "update job_version set is_enabled = true where job_name = '" + job.value() + "'");
    planner.plan();
    assertThat(ports.runs().list(job, 10, null)).isEmpty();
  }

  @Test
  void oneBrokenJobDoesNotStopTheOthers() {
    final JobName broken = job("a-broken", "1 1 1 1 *");
    final JobName healthy = job("b-healthy", "0 * * * *");
    ScheduleCalendar calendar = ports.calendar();
    ScheduleCalendar failing =
        new ScheduleCalendar() {
          @Override
          public boolean isValid(String expression) {
            return true;
          }

          @Override
          public Optional<Instant> next(String expression, Instant after) {
            if (expression.startsWith("1 1")) {
              throw new IllegalArgumentException("broken");
            }
            return calendar.next(expression, after);
          }
        };
    RunPlanner tested =
        new RunPlanner(
            new RunPorts(
                ports.jobs(),
                ports.runs(),
                ports.queue(),
                ports.schedules(),
                ports.cursors(),
                failing,
                ports.metrics()),
            clock,
            3);
    tested.plan();
    clock.advance(Duration.ofHours(1));
    tested.plan();
    only(healthy);
    assertThat(ports.runs().list(broken, 10, null)).isEmpty();
  }

  @Test
  @Tag("JOB-006")
  void readsSchedulesInUtc() {
    TimeZone before = TimeZone.getDefault();
    TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
    try {
      JobName job = job("nightly", "30 2 * * *");
      planner.plan();
      assertThat(ports.schedules().find(job).orElseThrow().nextFireAt().toString())
          .endsWith("T02:30:00Z");
    } finally {
      TimeZone.setDefault(before);
    }
  }

  @Test
  @Tag("CON-005")
  void workersTakeDifferentRuns() throws Exception {
    List<JobName> jobs = List.of(job("a", null), job("b", null), job("c", null), job("d", null));
    jobs.forEach(job -> runs.start(OPERATOR, job, null));
    Set<JobName> taken = ConcurrentHashMap.newKeySet();
    List<Boolean> worked =
        Concurrently.run(
            Collections.nCopies(
                4,
                () ->
                    worker(
                            "w",
                            context -> {
                              assertThat(taken.add(context.job().name())).isTrue();
                              return StepResult.done(null);
                            })
                        .workOnNext()));
    assertThat(worked).containsOnly(true);
    assertThat(taken).containsExactlyInAnyOrderElementsOf(jobs);
    jobs.forEach(job -> assertThat(only(job).state()).isEqualTo(RunState.COMPLETED));
  }

  @Test
  @Tag("RESOURCE-004")
  void poolWorksOnNoMoreRunsThanItHasThreads() {
    for (int i = 0; i < 3; i++) {
      runs.start(OPERATOR, job("pool", null), null);
    }
    AtomicInteger working = new AtomicInteger();
    CountDownLatch finish = new CountDownLatch(1);
    WorkerPool pool =
        new WorkerPool(
            worker(
                "w",
                context -> {
                  working.incrementAndGet();
                  awaitQuietly(finish);
                  return StepResult.done(null);
                }),
            2,
            Duration.ofMillis(10));
    pool.start();
    try {
      await().atMost(Duration.ofSeconds(10)).until(() -> working.get() == 2);
      await()
          .during(Duration.ofMillis(300))
          .atMost(Duration.ofSeconds(2))
          .until(() -> working.get() == 2);
      finish.countDown();
      await().atMost(Duration.ofSeconds(10)).until(() -> working.get() == 3);
    } finally {
      pool.stop();
    }
  }
}
