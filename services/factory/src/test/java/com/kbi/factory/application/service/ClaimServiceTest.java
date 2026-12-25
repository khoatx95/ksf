package com.kbi.factory.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.factory.application.model.command.ClaimRenewalCommand;
import com.kbi.factory.application.model.command.NewRunCommand;
import com.kbi.factory.application.model.command.ProblemReportCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.query.TaskQuery;
import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.model.result.ClaimedJob;
import com.kbi.factory.application.model.result.ProjectSummary;
import com.kbi.factory.application.port.out.ClaimStore;
import com.kbi.factory.application.port.out.JobStore;
import com.kbi.factory.application.port.out.ProjectMetrics;
import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.application.port.out.RunMetrics;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.ClaimNotHeldException;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.exception.InvalidProblemReportException;
import com.kbi.factory.domain.exception.InvalidRunTransitionException;
import com.kbi.factory.domain.exception.OperationNotPermittedException;
import com.kbi.factory.domain.exception.RunClaimedException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.ProjectRole;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.domain.model.RunTransition;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Who holds a run, for how long, and what only the holder may do. */
class ClaimServiceTest {

  private static final Instant START = Instant.parse("2026-12-22T10:00:00Z");
  private static final Duration TTL = Duration.ofMinutes(15);

  private final Fakes fakes = new Fakes();
  private final ProjectId project = fakes.project.id();
  private final AgentCaller first = agent("dev", "one");
  private final AgentCaller second = agent("dev", "two");
  private final ClaimService service =
      new ClaimService(
          new RunPorts(fakes, fakes, new NoJobs(), new InMemoryStorage(), fakes),
          new AccessPorts(fakes, fakes),
          new AuditPorts(fakes.published::add, () -> "trace", fakes.clock),
          TTL,
          new TaskFiles(
              new InMemorySubmissions(), new InMemoryScaffolds(), false, null, new InMemoryMain()),
          ProductMain.NONE);
  private final ClaimUpkeepService upkeep =
      new ClaimUpkeepService(
          new RunPorts(fakes, fakes, new NoJobs(), new InMemoryStorage(), fakes),
          new AccessPorts(fakes, fakes),
          new AuditPorts(fakes.published::add, () -> "trace", fakes.clock),
          TTL);

  private AgentCaller agent(String subject, String session) {
    return new AgentCaller(new Caller(subject), project, session);
  }

  private Optional<AgentTask> ask(AgentCaller agent, @Nullable RunId run, @Nullable ClaimId claim) {
    return service.getTask(agent, new TaskQuery(run, claim));
  }

  private AgentTask take(AgentCaller agent) {
    return ask(agent, null, null).orElseThrow();
  }

  @Test
  void givesTheOldestWaitingRunToOneAgent() {
    final Run second = fakes.waiting(2);
    Run oldest = fakes.waiting(1);

    AgentTask task = take(first);

    assertThat(task.run().id()).isEqualTo(oldest.id());
    assertThat(task.run().state()).isEqualTo(RunState.AGENT_WORKING);
    assertThat(task.claim().holder()).isEqualTo("dev");
    assertThat(task.claim().session()).isEqualTo("one");
    assertThat(task.claim().expiresAt()).isEqualTo(START.plus(TTL));
    assertThat(task.files()).containsExactly("input/1", "rules/coding-rules.md");
    assertThat(take(this.second).run().id()).isEqualTo(second.id());
    assertThat(ask(this.second, null, null)).isEmpty();
    assertThat(fakes.published)
        .extracting(AuditEvent::action)
        .containsExactly(AuditAction.RUN_CLAIMED, AuditAction.RUN_CLAIMED);
  }

  @Test
  void refusesHeldRunWithoutItsClaimIdAndRenewsWithIt() {
    Run run = fakes.waiting(1);
    final ClaimId claim = take(first).claim().claimId();
    fakes.advance(Duration.ofMinutes(10));

    assertThatThrownBy(() -> ask(second, run.id(), null))
        .isInstanceOfSatisfying(
            RunClaimedException.class,
            refused -> assertThat(refused.expiresAt()).isEqualTo(START.plus(TTL)));
    assertThatThrownBy(() -> ask(second, run.id(), ClaimId.random()))
        .isInstanceOf(RunClaimedException.class);
    AgentTask again = ask(first, null, claim).orElseThrow();

    assertThat(again.claim().claimId()).isEqualTo(claim);
    assertThat(again.claim().expiresAt()).isEqualTo(START.plus(Duration.ofMinutes(25)));
    assertThat(fakes.claimOn(run).expiresAt()).isEqualTo(again.claim().expiresAt());
  }

  @Test
  void givesTheRunOfSilentAgentToAnother() {
    Run run = fakes.waiting(1);
    ClaimId lost = take(first).claim().claimId();
    fakes.advance(TTL);

    AgentTask taken = ask(second, run.id(), null).orElseThrow();

    assertThat(taken.claim().session()).isEqualTo("two");
    assertThat(taken.claim().claimId()).isNotEqualTo(lost);
    assertThat(fakes.expiredClaims).isEqualTo(1);
    assertThatThrownBy(() -> service.submitWork(first, run.id(), lost))
        .isInstanceOf(ClaimNotHeldException.class);
  }

  @Test
  void expiresClaimsOfSilentAgentsOnly() {
    final Run silent = fakes.waiting(1);
    take(first);
    fakes.advance(Duration.ofMinutes(14));
    final Run active = fakes.waiting(2);
    take(second);
    assertThat(upkeep.expireClaims()).isZero();
    fakes.advance(Duration.ofMinutes(1));

    assertThat(upkeep.expireClaims()).isEqualTo(1);

    assertThat(fakes.stateOf(silent)).isEqualTo(RunState.WAITING_FOR_AGENT);
    assertThat(fakes.stateOf(active)).isEqualTo(RunState.AGENT_WORKING);
    assertThat(fakes.claims).containsOnlyKeys(active.id());
    assertThat(fakes.expiredClaims).isEqualTo(1);
    assertThat(fakes.published)
        .extracting(AuditEvent::action)
        .endsWith(AuditAction.RUN_CLAIM_EXPIRED);
  }

  @Test
  void keepsClaimThatWasRenewedWhileItExpired() {
    fakes.waiting(1);
    take(first);
    fakes.advance(TTL);
    fakes.renewedMeanwhile = true;

    assertThat(upkeep.expireClaims()).isZero();
    assertThat(fakes.expiredClaims).isZero();
  }

  @Test
  void letsOnlyTheHolderSubmit() {
    Run run = fakes.waiting(1);
    ClaimId claim = take(first).claim().claimId();
    AgentCaller other = agent("colleague", "one");

    assertThatThrownBy(() -> service.submitWork(other, run.id(), claim))
        .isInstanceOf(ClaimNotHeldException.class);
    Run submitted = service.submitWork(first, run.id(), claim);

    assertThat(submitted.state()).isEqualTo(RunState.FACTORY_RUNNING);
    assertThat(fakes.queued).containsExactly(FactoryStep.CHECK_SUBMISSION);
    assertThat(fakes.claims).isEmpty();
  }

  @Test
  void pausesTheRunWithTheReportedProblem() {
    Run run = fakes.waiting(1);
    ClaimId claim = take(first).claim().claimId();

    for (String unusable : List.of("  ", "x".repeat(4001))) {
      assertThatThrownBy(
              () -> service.report(first, new ProblemReportCommand(run.id(), claim, unusable)))
          .isInstanceOf(InvalidProblemReportException.class);
    }
    Run paused =
        service.report(first, new ProblemReportCommand(run.id(), claim, " The input is empty. "));

    assertThat(paused.state()).isEqualTo(RunState.PAUSED);
    assertThat(fakes.notes).containsExactly("The input is empty.");
    assertThat(fakes.claims).isEmpty();
  }

  @Test
  void letsPersonReleaseStuckClaim() {
    Run run = fakes.waiting(1);
    take(first);

    assertThatThrownBy(() -> upkeep.release(new Caller("approver"), project, run.id()))
        .isInstanceOf(OperationNotPermittedException.class);
    Run released = upkeep.release(new Caller("admin"), project, run.id());

    assertThat(released.state()).isEqualTo(RunState.WAITING_FOR_AGENT);
    assertThat(fakes.claims).isEmpty();
    assertThat(fakes.expiredClaims).isZero();
    assertThat(fakes.published)
        .extracting(AuditEvent::action)
        .endsWith(AuditAction.RUN_CLAIM_RELEASED);
    assertThatThrownBy(() -> upkeep.release(new Caller("admin"), project, run.id()))
        .isInstanceOf(InvalidRunTransitionException.class);
  }

  @Test
  void asksForDeveloperAndKnownRun() {
    fakes.waiting(1);

    assertThatThrownBy(() -> take(agent("approver", "one")))
        .isInstanceOf(OperationNotPermittedException.class);
    assertThatThrownBy(() -> ask(first, RunId.random(), null))
        .isInstanceOf(RunNotFoundException.class);
  }

  @Test
  void renewsTheClaimsOfTheSession() {
    final Run run = fakes.waiting(1);
    take(first);
    fakes.advance(Duration.ofMinutes(5));

    upkeep.renew(second, null);
    assertThat(fakes.claimOn(run).expiresAt()).isEqualTo(START.plus(TTL));
    upkeep.renew(first, null);

    assertThat(fakes.claimOn(run).expiresAt()).isEqualTo(START.plus(Duration.ofMinutes(20)));
  }

  /** Runs, claims and one project in memory, with the rules the database keeps. */
  private static final class Fakes
      implements RunStore, ClaimStore, ProjectStore, ProjectMetrics, RunMetrics {

    final Project project =
        new Project(
            ProjectId.random(),
            new ProjectName("claims"),
            false,
            List.of(
                new Member("dev", Set.of(ProjectRole.DEVELOPER)),
                new Member("colleague", Set.of(ProjectRole.DEVELOPER)),
                new Member("admin", Set.of(ProjectRole.ADMINISTRATOR)),
                new Member("approver", Set.of(ProjectRole.APPROVER))),
            0);
    final Map<RunId, Run> runs = new LinkedHashMap<>();
    final Map<RunId, RunClaim> claims = new LinkedHashMap<>();
    final List<AuditEvent> published = new ArrayList<>();
    final List<FactoryStep> queued = new ArrayList<>();
    final List<String> notes = new ArrayList<>();
    Instant now = START;
    final Clock clock = new AdjustableClock(() -> now);
    int expiredClaims;
    boolean renewedMeanwhile;

    RunClaim claimOn(Run run) {
      return Objects.requireNonNull(claims.get(run.id()));
    }

    RunState stateOf(Run run) {
      return Objects.requireNonNull(runs.get(run.id())).state();
    }

    void advance(Duration by) {
      now = now.plus(by);
    }

    Run waiting(int number) {
      Run run =
          Run.created(RunId.random(), project.id(), 1, "dev", now)
              .on(RunEvent.START, now)
              .numbered(number);
      runs.put(run.id(), run);
      return run;
    }

    @Override
    public void apply(RunChangeCommand change) {
      if (change.onlyIfClaimExpired() && renewedMeanwhile) {
        throw new ConcurrentRunChangeException();
      }
      runs.put(change.after().id(), change.after());
      RunClaim grant = change.grant();
      if (grant != null) {
        claims.put(grant.runId(), grant);
      } else if (change.transition().from() == RunState.AGENT_WORKING) {
        claims.remove(change.after().id());
      }
      FactoryStep step = change.nextStep();
      if (step != null) {
        queued.add(step);
      }
      String note = change.transition().note();
      if (note != null) {
        notes.add(note);
      }
    }

    @Override
    public Run create(NewRunCommand command, AuditEvent event) {
      throw new UnsupportedOperationException("Claims start no run");
    }

    @Override
    public void create(Project created, AuditEvent event) {
      throw new UnsupportedOperationException("The project exists");
    }

    @Override
    public Optional<Run> find(ProjectId projectId, RunId runId) {
      return Optional.ofNullable(runs.get(runId)).filter(run -> run.projectId().equals(projectId));
    }

    @Override
    public Optional<RunClaim> find(RunId runId) {
      return Optional.ofNullable(claims.get(runId));
    }

    @Override
    public Optional<Project> find(ProjectId id) {
      return Optional.of(project).filter(found -> found.id().equals(id));
    }

    @Override
    public Optional<Run> oldestWaiting(ProjectId projectId) {
      return runs.values().stream()
          .filter(run -> run.state() == RunState.WAITING_FOR_AGENT)
          .min(Comparator.comparingInt(Run::number));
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
    public Optional<RunClaim> findById(ProjectId projectId, ClaimId claimId) {
      return claims.values().stream().filter(claim -> claim.claimId().equals(claimId)).findFirst();
    }

    @Override
    public void renew(ClaimRenewalCommand renewal) {
      claims.replaceAll((run, claim) ->
          claim.holder().equals(renewal.holder())
                  && !claim.isExpired(renewal.now())
                  && (claim.session().equals(renewal.session())
                      || claim.claimId().equals(renewal.claimId()))
              ? claim.renewedUntil(renewal.until())
              : claim);
    }

    @Override
    public boolean maySendLate(RunId runId, ClaimId claimId, String holder) {
      return false;
    }

    @Override
    public List<RunClaim> expired(Instant at, int limit) {
      return claims.values().stream().filter(claim -> claim.isExpired(at)).limit(limit).toList();
    }

    @Override
    public void update(Project changed, AuditEvent event) {
      throw new UnsupportedOperationException("The project does not change");
    }

    @Override
    public Optional<Project> findForMember(ProjectId id, String subject) {
      return Optional.of(project).filter(found -> found.member(subject).isPresent());
    }

    @Override
    public List<ProjectSummary> listForMember(
        String subject, @Nullable String afterName, int limit) {
      return List.of();
    }

    @Override
    public void projectCreated() {
      throw new UnsupportedOperationException("The project exists");
    }

    @Override
    public void accessDenied() {
      // Counted by the adapter; nothing to check here.
    }

    @Override
    public void runStarted() {
      throw new UnsupportedOperationException("Claims start no run");
    }

    @Override
    public void jobRetried() {
      throw new UnsupportedOperationException("Claims run no job");
    }

    @Override
    public void runPaused() {
      // No test reads this counter here.
    }

    @Override
    public void claimExpired() {
      expiredClaims++;
    }
  }

  /** Claims queue jobs through the run change; none is taken here. */
  private static final class NoJobs implements JobStore {

    @Override
    public void defer(ClaimedJob job, Instant now, Instant availableAt) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Optional<ClaimedJob> claim(Instant now, Instant leasedUntil) {
      return Optional.empty();
    }

    @Override
    public void retry(ClaimedJob job, Instant now, Instant availableAt) {
      throw new UnsupportedOperationException("No job is taken");
    }

    @Override
    public int failedAttempts(RunId runId, FactoryStep step) {
      return 0;
    }

    @Override
    public void renewLeases(Instant claimedAfter, Instant leasedUntil) {
      throw new UnsupportedOperationException("No job is taken");
    }
  }

  /** A clock that reads the fake's time. */
  private static final class AdjustableClock extends Clock {

    private final InstantSource source;

    private AdjustableClock(InstantSource source) {
      this.source = source;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return source.instant();
    }
  }
}
