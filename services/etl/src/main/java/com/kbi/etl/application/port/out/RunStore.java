package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.command.NewRunCommand;
import com.kbi.etl.application.model.command.RunChangeCommand;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunTransition;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The runs and their history. */
public interface RunStore {

  /**
   * Adds a run. Answers false, and adds nothing, when the job has a live run or another instance
   * already answered the schedule.
   */
  boolean create(NewRunCommand command);

  /** The run. */
  Optional<Run> find(UUID id);

  /** At most {@code limit} runs of a job, newest first, before the position. */
  List<Run> list(JobName job, int limit, @Nullable String before);

  /** The position of a run in the list. */
  String position(Run run);

  /** The newest run of a job. */
  Optional<Run> latest(JobName job);

  /** The newest run of each job that is not live any more. */
  List<Run> latestFinished();

  /** Whether a run of the job already reads the other run. */
  boolean isRead(JobName reader, UUID input);

  /** The history of a run, oldest first. */
  List<RunTransition> history(UUID id);

  /**
   * Stores a transition; refused when the run left the state that the change was based on, when its
   * worker lost the lease, or when a restart meets another live run.
   */
  void apply(RunChangeCommand command);
}
