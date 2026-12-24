package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.Scaffold;
import java.time.Instant;
import java.util.Optional;

/** The scaffold of each run, which is written once and never changes. */
public interface ScaffoldStore {

  /** Stores the run's scaffold; false when the run already has one, which stays. */
  boolean save(ProjectId projectId, RunId runId, Scaffold scaffold, Instant at);

  /** The scaffold of a run of the project; empty while it has none. */
  Optional<Scaffold> find(ProjectId projectId, RunId runId);

  /** Whether the run has a scaffold, so its design can no longer change. */
  boolean exists(RunId runId);
}
