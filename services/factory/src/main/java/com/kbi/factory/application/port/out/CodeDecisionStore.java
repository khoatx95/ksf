package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.CodeDecisionRecord;
import com.kbi.factory.application.model.command.RecordCodeApprovalCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.result.ApprovalTally;
import com.kbi.factory.domain.model.Approval;
import com.kbi.factory.domain.model.RunId;
import java.util.List;

/** Stores what people decided on code. A decision is never changed. */
public interface CodeDecisionStore {

  /**
   * Records an approval and, when the version then has enough, applies the change of the command,
   * as one transaction. Counts the eligible people who approved the version. An approval the person
   * gave before is not recorded again. Fails with a concurrent change error when the run changed.
   */
  ApprovalTally approve(RecordCodeApprovalCommand command);

  /** Records a rejection together with the change of its run. */
  void reject(CodeDecisionRecord decision, RunChangeCommand change);

  /** The approvals of the run's code version, oldest first. */
  List<Approval> approvals(RunId runId, int codeVersion);
}
