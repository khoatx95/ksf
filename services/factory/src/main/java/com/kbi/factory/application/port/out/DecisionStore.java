package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.DecisionRecord;
import com.kbi.factory.application.model.command.RecordApprovalCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.result.ApprovalTally;
import com.kbi.factory.domain.model.Approval;
import com.kbi.factory.domain.model.DesignRevision;
import com.kbi.factory.domain.model.ProjectId;
import java.util.List;
import java.util.Optional;

/** Stores what people decided. A decision is never changed. */
public interface DecisionStore {

  /**
   * Records an approval and, when the version then has enough, applies the change of the command,
   * as one transaction. Counts the eligible people who approved the version. An approval the person
   * gave before is not recorded again. Fails with a concurrent change error when the run changed.
   */
  ApprovalTally approve(RecordApprovalCommand command);

  /** Records a rejection together with the change of its run. */
  void reject(DecisionRecord decision, RunChangeCommand change);

  /** The approvals of the design version, oldest first. */
  List<Approval> approvals(DesignRevision design);

  /** The latest design version of the project that got all its approvals, other than this one. */
  Optional<Integer> lastApprovedDesign(ProjectId projectId, int otherThan);

  /** The latest design version of the project this person decided on, other than this one. */
  Optional<Integer> lastDecidedDesign(ProjectId projectId, String subject, int otherThan);
}
