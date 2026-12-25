package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.RunJobEntity;
import com.kbi.factory.adapter.out.persistence.mapping.ProjectMapper;
import com.kbi.factory.adapter.out.persistence.mapping.RunMapper;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunClaimRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunJobRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunLateClaimRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunStepRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunTransitionRepository;
import com.kbi.factory.application.model.command.JobSettlementCommand;
import com.kbi.factory.application.model.command.NewRunCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.domain.exception.ActiveRunLimitException;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.domain.model.RunTransition;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Stores runs in PostgreSQL. A state change, its history entry, its audit event and its jobs share
 * one transaction, so a job exists exactly when the state that requires it does.
 */
public final class RunStoreAdapter implements RunStore {

  private static final List<String> FINISHED =
      Arrays.stream(RunState.values()).filter(RunState::isTerminal).map(Enum::name).toList();

  /** The events that end a run at any point; what is still queued for it is dropped. */
  private static final Set<RunEvent> ENDING =
      EnumSet.of(RunEvent.STOP, RunEvent.MERGED, RunEvent.CLOSED);

  private final RunRepository runs;
  private final RunTransitionRepository transitions;
  private final RunJobRepository jobs;
  private final RunStepRepository steps;
  private final RunClaimRepository claims;
  private final RunLateClaimRepository lateClaims;
  private final AuditEventRepository events;
  private final TransactionOperations transactions;

  /** Stores runs with their history, jobs and audit events. */
  public RunStoreAdapter(
      RunRepository runs,
      RunTransitionRepository transitions,
      RunJobRepository jobs,
      RunStepRepository steps,
      RunClaimRepository claims,
      RunLateClaimRepository lateClaims,
      AuditEventRepository events,
      TransactionOperations transactions) {
    this.runs = runs;
    this.transitions = transitions;
    this.jobs = jobs;
    this.steps = steps;
    this.claims = claims;
    this.lateClaims = lateClaims;
    this.events = events;
    this.transactions = transactions;
  }

  @Override
  public Run create(NewRunCommand command, AuditEvent event) {
    Run run = command.run();
    UUID projectId = run.projectId().value();
    return Objects.requireNonNull(
        transactions.execute(status -> {
          // Taking the number first locks the project's run starts until this one commits.
          Run numbered = run.numbered(runs.nextNumber(projectId, run.createdAt(), run.startedBy()));
          if (runs.countByProjectIdAndRunStateNotIn(projectId, FINISHED)
              >= command.maxActiveRuns()) {
            throw new ActiveRunLimitException();
          }
          runs.save(RunMapper.toEntity(numbered));
          transitions.save(RunMapper.toEntity(run.id().value(), command.transition()));
          events.save(ProjectMapper.toEntity(event));
          return numbered;
        }));
  }

  @Override
  public void apply(RunChangeCommand change) {
    transactions.executeWithoutResult(status -> {
      Run after = change.after();
      RunTransition transition = change.transition();
      // The run row first, always, so two changes of one run cannot deadlock on its jobs.
      int changed =
          runs.updateIfUnchanged(
              after.id().value(),
              after.version() - 1,
              after.state().name(),
              transition.occurredAt(),
              transition.actor());
      if (changed == 0) {
        throw new ConcurrentRunChangeException();
      }
      JobSettlementCommand settlement = change.settlement();
      if (settlement != null) {
        settle(settlement, change);
      }
      settleClaim(change);
      if (ENDING.contains(transition.event())) {
        jobs.cancel(after.id().value(), transition.occurredAt(), transition.actor());
      }
      FactoryStep nextStep = change.nextStep();
      if (nextStep != null) {
        queue(after, nextStep, transition);
      }
      transitions.save(RunMapper.toEntity(after.id().value(), transition));
      events.save(ProjectMapper.toEntity(change.event()));
    });
  }

  @Override
  public Optional<Run> find(ProjectId projectId, RunId runId) {
    return runs.findByIdAndProjectId(runId.value(), projectId.value()).map(RunMapper::toRun);
  }

  @Override
  public Optional<Run> oldestWaiting(ProjectId projectId) {
    return runs.findFirstByProjectIdAndRunStateOrderByRunNumber(
            projectId.value(), RunState.WAITING_FOR_AGENT.name())
        .map(RunMapper::toRun);
  }

  @Override
  public Optional<RunTransition> latest(RunId runId, RunEvent event) {
    return transitions
        .findFirstByIdRunIdAndEventNameOrderByIdTransitionNumberDesc(runId.value(), event.name())
        .map(RunMapper::toTransition);
  }

  @Override
  public List<Run> list(ProjectId projectId, int beforeNumber, int limit) {
    return runs
        .findByProjectIdAndRunNumberLessThanOrderByRunNumberDesc(
            projectId.value(), beforeNumber, Limit.of(limit))
        .stream()
        .map(RunMapper::toRun)
        .toList();
  }

  @Override
  public List<RunTransition> history(RunId runId, long afterNumber, int limit) {
    return transitions
        .findByIdRunIdAndIdTransitionNumberGreaterThanOrderByIdTransitionNumber(
            runId.value(), afterNumber, Limit.of(limit))
        .stream()
        .map(RunMapper::toTransition)
        .toList();
  }

  /** Grants the claim of the change, or ends the one of the work that the change leaves. */
  private void settleClaim(RunChangeCommand change) {
    RunClaim grant = change.grant();
    if (grant != null) {
      claims.save(RunMapper.toEntity(grant));
      lateClaims.rememberLatest(
          grant.runId().value(), grant.claimId().value(), grant.holder(), grant.claimedAt());
      return;
    }
    RunTransition transition = change.transition();
    if (transition.from() != RunState.AGENT_WORKING) {
      return;
    }
    UUID runId = change.after().id().value();
    if (!change.onlyIfClaimExpired()) {
      claims.deleteClaim(runId);
      // Ended by what happened to the run, not by time: nothing may follow late.
      lateClaims.forgetLatest(runId);
      return;
    }
    // The delete waits for a renewal in progress and then leaves the renewed claim.
    if (claims.deleteExpired(runId, transition.occurredAt()) == 0 && claims.existsByRunId(runId)) {
      throw new ConcurrentRunChangeException();
    }
  }

  private void settle(JobSettlementCommand settlement, RunChangeCommand change) {
    RunTransition transition = change.transition();
    int released =
        jobs.release(
            settlement.job().id(),
            settlement.job().leaseToken(),
            settlement.failed() ? "FAILED" : "DONE",
            transition.occurredAt(),
            transition.occurredAt(),
            transition.actor());
    if (released == 0) {
      // Another worker holds the job now: nothing of this result may be written.
      throw new ConcurrentRunChangeException();
    }
    if (settlement.failed()) {
      steps.recordFailure(
          change.after().id().value(),
          settlement.job().step().name(),
          transition.occurredAt(),
          transition.actor());
    }
  }

  private void queue(Run run, FactoryStep step, RunTransition transition) {
    jobs.save(
        new RunJobEntity(
            UUID.randomUUID(),
            run.id().value(),
            run.projectId().value(),
            step.name(),
            "QUEUED",
            transition.occurredAt(),
            transition.occurredAt(),
            transition.actor()));
  }
}
