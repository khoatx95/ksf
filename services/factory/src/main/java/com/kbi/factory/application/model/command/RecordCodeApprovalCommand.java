package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.AuditEvent;
import java.util.Set;

/**
 * An approval of code to record.
 *
 * @param eligible who may approve now; approvals of others do not count
 * @param required how many of them have to approve
 * @param completion the change of the run when the approval is the last one needed
 * @param recorded the audit event of an approval that is not the last one needed
 */
public record RecordCodeApprovalCommand(
    CodeDecisionRecord decision,
    Set<String> eligible,
    int required,
    RunChangeCommand completion,
    AuditEvent recorded) {

  /** Keeps its own copy of the set. */
  public RecordCodeApprovalCommand {
    eligible = Set.copyOf(eligible);
  }
}
