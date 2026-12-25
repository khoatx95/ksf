package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.ProblemReportCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.query.TaskQuery;
import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.port.in.GetTaskUseCase;
import com.kbi.factory.application.port.in.ReportProblemUseCase;
import com.kbi.factory.application.port.in.SubmitRunWorkUseCase;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.InvalidProblemReportException;
import com.kbi.factory.domain.exception.RunClaimedException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.domain.model.RunTransition;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** Taking a run and what only the claim holder may do with it (PRD-004). */
public final class ClaimService
    implements GetTaskUseCase, ReportProblemUseCase, SubmitRunWorkUseCase {

  /** The longest problem description. */
  private static final int MAX_DESCRIPTION = 4000;

  private final RunPorts ports;
  private final ProjectAccess access;
  private final AuditTrail audit;
  private final RunChanges changes;
  private final ClaimLifetime lifetime;
  private final TaskFiles taskFiles;
  private final ProductMain main;

  /** Wires the use cases; a claim lasts {@code claimTtl} after the last call of its holder. */
  public ClaimService(
      RunPorts ports,
      AccessPorts accessPorts,
      AuditPorts auditPorts,
      Duration claimTtl,
      TaskFiles taskFiles,
      ProductMain main) {
    this.ports = ports;
    this.main = main;
    this.taskFiles = taskFiles;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.audit = new AuditTrail(auditPorts);
    this.changes = new RunChanges(ports.runs(), this.audit);
    this.lifetime = new ClaimLifetime(ports, changes, claimTtl);
  }

  @Override
  public Optional<AgentTask> getTask(AgentCaller agent, TaskQuery query) {
    access.requireDeveloper(agent.caller(), agent.projectId());
    return select(agent.projectId(), query).flatMap(run -> hold(agent, run, query.claimId()));
  }

  @Override
  public Run report(AgentCaller agent, ProblemReportCommand command) {
    access.requireDeveloper(agent.caller(), agent.projectId());
    String description = command.description().strip();
    if (description.isEmpty() || description.length() > MAX_DESCRIPTION) {
      throw new InvalidProblemReportException();
    }
    Run run = requireHeld(agent, command.runId(), command.claimId());
    Run paused =
        changes.apply(
            RunChanges.Change.of(
                    run,
                    RunEvent.PROBLEM_REPORTED,
                    agent.caller().subject(),
                    AuditAction.RUN_PROBLEM_REPORTED)
                .noting(description));
    ports.metrics().runPaused();
    return paused;
  }

  @Override
  public Run submitWork(AgentCaller agent, RunId runId, ClaimId claimId) {
    access.requireDeveloper(agent.caller(), agent.projectId());
    Run run = requireHeld(agent, runId, claimId);
    return changes.apply(
        RunChanges.Change.of(
                run, RunEvent.SUBMIT, agent.caller().subject(), AuditAction.RUN_WORK_SUBMITTED)
            .queueing(FactoryStep.CHECK_SUBMISSION));
  }

  private Optional<Run> select(ProjectId projectId, TaskQuery query) {
    RunId runId = query.runId();
    if (runId != null) {
      return Optional.of(require(projectId, runId));
    }
    ClaimId claimId = query.claimId();
    if (claimId != null) {
      Optional<Run> held =
          ports
              .claims()
              .findById(projectId, claimId)
              .map(claim -> require(projectId, claim.runId()));
      if (held.isPresent()) {
        return held;
      }
    }
    return ports.runs().oldestWaiting(projectId);
  }

  /**
   * The task of the run, which the agent holds afterwards; empty when the run paused instead
   * because {@code main} changed under it.
   */
  private Optional<AgentTask> hold(AgentCaller agent, Run run, @Nullable ClaimId claimId) {
    String subject = agent.caller().subject();
    Instant now = audit.now();
    Run waiting = run;
    if (run.state() == RunState.AGENT_WORKING) {
      Optional<RunClaim> current =
          ports.claims().find(run.id()).filter(claim -> !claim.isExpired(now));
      if (current.isPresent()) {
        RunClaim claim = current.get();
        if (claimId == null || !claim.isHeldBy(subject, claimId, now)) {
          throw new RunClaimedException(claim.expiresAt());
        }
        lifetime.renew(agent, claimId, now);
        return Optional.of(task(run, claim.renewedUntil(lifetime.until(now))));
      }
      waiting = lifetime.expire(run, JobService.ACTOR);
    }
    if (waiting.state() == RunState.WAITING_FOR_AGENT && paused(waiting)) {
      return Optional.empty();
    }
    RunClaim grant =
        new RunClaim(
            waiting.id(),
            waiting.projectId(),
            ClaimId.random(),
            subject,
            agent.session(),
            now,
            lifetime.until(now));
    Run working =
        changes.apply(
            RunChanges.Change.of(waiting, RunEvent.CLAIM, subject, AuditAction.RUN_CLAIMED)
                .granting(grant));
    return Optional.of(task(working, grant));
  }

  /** Brings the run up to date with {@code main}; true when it paused instead. */
  private boolean paused(Run run) {
    Optional<String> reason = main.prepare(run);
    reason.ifPresent(why -> {
      changes.apply(
          RunChanges.Change.of(run, RunEvent.MAIN_CHANGED, JobService.ACTOR, AuditAction.RUN_PAUSED)
              .noting(why));
      ports.metrics().runPaused();
    });
    return reason.isPresent();
  }

  private Run requireHeld(AgentCaller agent, RunId runId, ClaimId claimId) {
    return HeldClaim.require(ports, agent, runId, claimId, audit.now());
  }

  private Run require(ProjectId projectId, RunId runId) {
    return ports.runs().find(projectId, runId).orElseThrow(RunNotFoundException::new);
  }

  private AgentTask task(Run run, RunClaim claim) {
    // The latest reason the work came back: a rejection, the verdict that the design is wrong
    // (PRD-011) or a conflict with main (PRD-012).
    String rejection =
        Stream.of(
                RunEvent.REJECT,
                RunEvent.DESIGN_WRONG,
                RunEvent.PUBLISH_CONFLICT,
                RunEvent.CHECKS_FAILED)
            .flatMap(event -> ports.runs().latest(run.id(), event).stream())
            .max(Comparator.comparingLong(RunTransition::number))
            .map(RunTransition::note)
            .orElse(null);
    return taskFiles.task(run, claim, rejection);
  }
}
