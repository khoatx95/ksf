package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.NewRunCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunTransition;
import java.util.List;
import java.util.Optional;

/** Stores runs and their history. Every change is written as a whole, or not at all. */
public interface RunStore {

  /**
   * Saves a started run under the next number of its project; fails with a run limit error when the
   * project already has the most unfinished runs.
   */
  Run create(NewRunCommand command, AuditEvent event);

  /**
   * Saves a change; fails with a concurrent change error when the stored run changed, or the job it
   * settles is no longer held by this worker, or an expiry finds the claim renewed. A stop also
   * cancels the run's unfinished jobs.
   */
  void apply(RunChangeCommand change);

  /** The run, if it belongs to the project. */
  Optional<Run> find(ProjectId projectId, RunId runId);

  /** The run of the project that has waited longest for an agent. */
  Optional<Run> oldestWaiting(ProjectId projectId);

  /** The latest history entry of the run with this event. */
  Optional<RunTransition> latest(RunId runId, RunEvent event);

  /** At most {@code limit} runs with a number below {@code beforeNumber}, newest first. */
  List<Run> list(ProjectId projectId, int beforeNumber, int limit);

  /** At most {@code limit} history entries after {@code afterNumber}, oldest first. */
  List<RunTransition> history(RunId runId, long afterNumber, int limit);
}
