package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.in.RedoDesignUseCase;
import com.kbi.factory.application.port.in.ResumeRunUseCase;
import com.kbi.factory.application.port.out.RecoveryStore;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.BuildPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.InvalidRunTransitionException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.domain.model.RunTransition;
import java.util.Comparator;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** The ways back for a paused run (PRD-011 FR-004): resume it, or redo its design. */
public final class RunRecoveryService implements ResumeRunUseCase, RedoDesignUseCase {

  private final RunPorts ports;
  private final BuildPorts builds;
  private final RecoveryStore recovery;
  private final ProjectAccess access;
  private final RunChanges changes;

  /** Wires the use cases to their ports. */
  public RunRecoveryService(
      RunPorts ports,
      BuildPorts builds,
      RecoveryStore recovery,
      AccessPorts accessPorts,
      AuditPorts auditPorts) {
    this.ports = ports;
    this.builds = builds;
    this.recovery = recovery;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.changes = new RunChanges(ports.runs(), new AuditTrail(auditPorts));
  }

  @Override
  public Run resume(Caller caller, ProjectId projectId, RunId runId) {
    access.requireDeveloperOrAdministrator(caller, projectId);
    Run run = paused(projectId, runId);
    FactoryStep step = stoppedStep(run);
    RunChanges.Change change =
        step == null
            ? RunChanges.Change.of(run, RunEvent.RESUME, caller.subject(), AuditAction.RUN_RESUMED)
            : RunChanges.Change.of(run, RunEvent.RETRY, caller.subject(), AuditAction.RUN_RESUMED)
                .queueing(step);
    return changes.apply(change, recovery::resume);
  }

  @Override
  public Run redoDesign(Caller caller, ProjectId projectId, RunId runId) {
    access.requireDeveloperOrAdministrator(caller, projectId);
    Run run = paused(projectId, runId);
    return changes.apply(
        RunChanges.Change.of(
            run, RunEvent.REDO_DESIGN, caller.subject(), AuditAction.RUN_DESIGN_REDONE),
        recovery::redoDesign);
  }

  private Run paused(ProjectId projectId, RunId runId) {
    Run run = ports.runs().find(projectId, runId).orElseThrow(RunNotFoundException::new);
    if (run.state() != RunState.PAUSED) {
      throw new InvalidRunTransitionException();
    }
    return run;
  }

  /**
   * The factory step to run again; null when the agent has to go on. A step that reached its limit
   * runs again, except a build that judged the code: the same code would fail the same way.
   */
  private @Nullable FactoryStep stoppedStep(Run run) {
    boolean limit =
        Stream.of(
                RunEvent.LIMIT_REACHED,
                RunEvent.PUBLISH_BLOCKED,
                RunEvent.PROBLEM_REPORTED,
                RunEvent.DESIGN_WRONG,
                RunEvent.MAIN_CHANGED)
            .flatMap(event -> ports.runs().latest(run.id(), event).stream())
            .max(Comparator.comparingLong(RunTransition::number))
            .filter(RunRecoveryService::stoppedByTheFactory)
            .isPresent();
    if (!limit) {
      return null;
    }
    FactoryStep step = recovery.lastStep(run.id()).orElse(null);
    return step == FactoryStep.BUILD && judged(run) ? null : step;
  }

  /** Whether the pause stopped a factory step, which a resume then runs again. */
  private static boolean stoppedByTheFactory(RunTransition entry) {
    return entry.event() == RunEvent.LIMIT_REACHED
        || entry.event() == RunEvent.PUBLISH_BLOCKED
        // Found by a step, not when an agent asked for the run (PRD-014).
        || (entry.event() == RunEvent.MAIN_CHANGED && entry.from() == RunState.FACTORY_RUNNING);
  }

  /** Whether the latest code version was built and found wanting. */
  private boolean judged(Run run) {
    int version = builds.code().latestVersion(run.id());
    Optional<CodeBuild> latest =
        builds.builds().latest(run.id()).filter(build -> build.codeVersion() == version);
    return latest
        .map(build ->
            build.status() == BuildStatus.FAILED
                || build.status() == BuildStatus.LIBRARY_MISSING
                || (build.status() == BuildStatus.PASSED
                    && builds
                        .builds()
                        .review(build.id())
                        .filter(review -> review.blocks(builds.builds().clearedAlarms(run.id())))
                        .isPresent()))
        .orElse(false);
  }
}
