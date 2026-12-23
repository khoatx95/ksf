package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.NewSubmissionCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntFunction;

/**
 * Stores the specs and designs of runs. A version is written with the record of its request and its
 * audit event, or not at all; stored versions never change. {@link SubmissionReader} reads them.
 */
public interface SubmissionStore {

  /** What the request ID stored in the project, if anything. */
  Optional<SubmissionRecord> findRequest(ProjectId projectId, UUID requestId);

  /**
   * Saves the spec under the project's next spec version, unless the request ID stored something
   * already: then that record is returned and nothing is written. Fails with a concurrent change
   * error when the run changed.
   */
  SubmissionRecord appendSpec(
      NewSubmissionCommand submission, Run run, Content spec, IntFunction<AuditEvent> audit);

  /**
   * Saves the design under the project's next design version together with the change of its run,
   * unless the request ID stored something already, as for a spec.
   */
  SubmissionRecord appendDesign(
      NewSubmissionCommand submission,
      DesignDocument design,
      int specVersion,
      IntFunction<RunChangeCommand> change);
}
