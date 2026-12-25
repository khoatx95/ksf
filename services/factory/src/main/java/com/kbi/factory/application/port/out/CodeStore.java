package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.CodeRecordCommand;
import com.kbi.factory.application.model.command.NewCodeVersionCommand;
import com.kbi.factory.application.model.command.NewSubmissionCommand;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.domain.model.CodeVersion;
import com.kbi.factory.domain.model.FileChange;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import java.util.List;
import java.util.Optional;
import java.util.function.IntFunction;

/** Stores the code versions of runs. A version is written whole and never changes. */
public interface CodeStore {

  /** The number of the run's latest code version; 0 while it has none. */
  int latestVersion(RunId runId);

  /**
   * The number of the run's latest code version of its current design; 0 while it has none. It
   * differs from {@link #latestVersion} only after the design was redone.
   */
  int currentVersion(RunId runId);

  /** The version with this number in the project. */
  Optional<CodeVersion> find(ProjectId projectId, int number);

  /** What the run's versions did last to each file they touched. */
  List<FileChange> changes(RunId runId);

  /** Every change that the run's versions up to this one made under src/test/, oldest first. */
  List<FileChange> testChanges(RunId runId, int upToVersion);

  /** What the run's versions up to this one did last to the file; empty when they did nothing. */
  Optional<FileChange> latestChange(RunId runId, int upToVersion, String path);

  /**
   * Saves the version under the project's next code version, with the record of its request, its
   * audit event and the change of the run that hands it over, unless the request ID stored
   * something already: then that record is returned and nothing is written. Fails with a concurrent
   * change error when the run changed or has a version after the base one.
   */
  SubmissionRecord append(
      NewSubmissionCommand submission,
      Run run,
      NewCodeVersionCommand version,
      IntFunction<CodeRecordCommand> written);
}
