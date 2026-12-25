package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.NewCodeVersionCommand;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.MainSnapshot;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.Optional;
import java.util.function.IntFunction;

/**
 * Keeps what {@code main} held each time a run took it (PRD-014). What was kept before the design
 * of a run was redone no longer counts.
 */
public interface MainStore {

  /** What the run took last. */
  Optional<MainSnapshot> latest(ProjectId projectId, RunId runId);

  /** What the run was scaffolded from; empty while it has no project or took none. */
  Optional<MainSnapshot> atScaffold(ProjectId projectId, RunId runId);

  /** The latest code version that the factory wrote for the run; 0 when it wrote none. */
  int reappliedVersion(RunId runId);

  /** Keeps what the run took; {@code scaffolding} marks what its project starts from. */
  void keep(Run run, MainSnapshot main, boolean scaffolding, Instant at);

  /**
   * Keeps what the run took and, in the same transaction, saves the run's reapplied files as the
   * project's next code version with its audit event. Returns the version's number. Fails with a
   * concurrent change error when the run changed or has a version after the base one.
   */
  int reapply(
      Run run,
      MainSnapshot main,
      NewCodeVersionCommand version,
      Instant at,
      IntFunction<AuditEvent> event);
}
