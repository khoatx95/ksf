package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Approval;
import com.kbi.factory.domain.model.BreakingChange;
import com.kbi.factory.domain.model.Run;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Everything a person looks at before deciding on a design (PRD-006 FR-002, FR-003).
 *
 * @param approved the latest approved design of the project, compared with the current one
 * @param lastReviewed the design the reviewer last decided on, compared with the current one
 * @param againstMain what breaks against the contract and migrations in {@code main} (PRD-014
 *     FR-005); null for a new product
 */
public record DesignReview(
    Run run,
    DesignSnapshot current,
    List<String> unansweredQuestions,
    List<Approval> approvals,
    int requiredApprovals,
    @Nullable DesignComparison approved,
    @Nullable DesignComparison lastReviewed,
    boolean decidable,
    @Nullable List<BreakingChange> againstMain) {

  /** Keeps its own copies of the lists. */
  public DesignReview {
    unansweredQuestions = List.copyOf(unansweredQuestions);
    approvals = List.copyOf(approvals);
    againstMain = againstMain == null ? null : List.copyOf(againstMain);
  }
}
