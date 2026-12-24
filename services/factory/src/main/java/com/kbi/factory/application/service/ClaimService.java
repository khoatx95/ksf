package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.ProblemReportCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.query.TaskQuery;
import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.port.in.GetTaskUseCase;
import com.kbi.factory.application.port.in.ReportProblemUseCase;
import com.kbi.factory.application.port.in.SubmitRunWorkUseCase;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.InvalidProblemReportException;
import com.kbi.factory.domain.exception.RunClaimedException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.ProjectFilePath;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.domain.model.RunTransition;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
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
  private final SubmissionReader submissions;
  private final boolean designStages;

  /**
   * Wires the use cases; a claim lasts {@code claimTtl} after the last call of its holder. With
   * {@code designStages} a task names the spec and design the run already has (PRD-005).
   */
  public ClaimService(
      RunPorts ports,
      AccessPorts accessPorts,
      AuditPorts auditPorts,
      Duration claimTtl,
      SubmissionReader submissions,
      boolean designStages) {
    this.ports = ports;
    this.submissions = submissions;
    this.designStages = designStages;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.audit = new AuditTrail(auditPorts);
    this.changes = new RunChanges(ports.runs(), this.audit);
    this.lifetime = new ClaimLifetime(ports, changes, claimTtl);
  }

  @Override
  public Optional<AgentTask> getTask(AgentCaller agent, TaskQuery query) {
    access.requireDeveloper(agent.caller(), agent.projectId());
    return select(agent.projectId(), query).map(run -> hold(agent, run, query.claimId()));
  }

  @Override
  public Run report(AgentCaller agent, ProblemReportCommand command) {
    access.requireDeveloper(agent.caller(), agent.projectId());
    String description = command.description().strip();
    if (description.isEmpty() || description.length() > MAX_DESCRIPTION) {
      throw new InvalidProblemReportException();
    }
    Run run = requireHeld(agent, command.runId(), command.claimId());
    return changes.apply(
        RunChanges.Change.of(
                run,
                RunEvent.PROBLEM_REPORTED,
                agent.caller().subject(),
                AuditAction.RUN_PROBLEM_REPORTED)
            .noting(description));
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

  /** The task of the run, which the agent holds afterwards. */
  private AgentTask hold(AgentCaller agent, Run run, @Nullable ClaimId claimId) {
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
        return task(run, claim.renewedUntil(lifetime.until(now)));
      }
      waiting = lifetime.expire(run, JobService.ACTOR);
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
    return task(working, grant);
  }

  private Run requireHeld(AgentCaller agent, RunId runId, ClaimId claimId) {
    return HeldClaim.require(ports, agent, runId, claimId, audit.now());
  }

  private Run require(ProjectId projectId, RunId runId) {
    return ports.runs().find(projectId, runId).orElseThrow(RunNotFoundException::new);
  }

  private AgentTask task(Run run, RunClaim claim) {
    List<String> files = new ArrayList<>();
    files.add(ProjectFilePath.input(run.inputVersion()));
    files.add(ProjectFilePath.CODING_RULES);
    Integer specVersion = null;
    if (designStages) {
      files.add(ProjectFilePath.SPEC_SCHEMA);
      OptionalInt spec = submissions.latestSpec(run.id());
      if (spec.isPresent()) {
        specVersion = spec.getAsInt();
        files.add(ProjectFilePath.spec(spec.getAsInt()));
      }
      submissions
          .latestDesign(run.id())
          .ifPresent(version ->
              submissions
                  .designFiles(run.projectId(), version)
                  .forEach(file -> files.add(ProjectFilePath.design(version, file))));
    }
    String rejection =
        ports.runs().latest(run.id(), RunEvent.REJECT).map(RunTransition::note).orElse(null);
    return new AgentTask(run, claim, files, specVersion, rejection);
  }
}
