package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Approval;
import com.kbi.factory.domain.model.ClearedAlarm;
import com.kbi.factory.domain.model.CodeReview;
import java.util.List;

/**
 * A review with what a person needs to decide on its code (PRD-011 FR-001).
 *
 * @param cleared the alarms of the run that were cleared
 * @param libraries that the version wants beyond the starter's
 * @param approvals of the reviewed version
 */
public record ReviewView(
    CodeReview review,
    List<ClearedAlarm> cleared,
    List<String> libraries,
    List<Approval> approvals,
    int requiredApprovals) {

  /** Keeps its own copies. */
  public ReviewView {
    cleared = List.copyOf(cleared);
    libraries = List.copyOf(libraries);
    approvals = List.copyOf(approvals);
  }
}
