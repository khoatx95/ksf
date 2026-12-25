package com.kbi.factory.adapter.in.web.mapping;

import com.kbi.factory.adapter.in.web.dto.response.CodeReviewResponse;
import com.kbi.factory.application.model.result.ReviewView;
import com.kbi.factory.domain.model.ClearedAlarm;
import com.kbi.factory.domain.model.CodeReview;
import java.util.List;

/** Code reviews to their responses. */
public final class CodeReviewWebMapper {

  private CodeReviewWebMapper() {}

  /** The response for a review and what was decided on it. */
  public static CodeReviewResponse toResponse(ReviewView view) {
    CodeReview review = view.review();
    List<ClearedAlarm> cleared = view.cleared();
    return new CodeReviewResponse(
        review.codeVersion(),
        review.treeDigest().value(),
        review.blocks(cleared),
        review.findings().stream()
            .map(finding ->
                new CodeReviewResponse.Finding(
                    finding.id(),
                    finding.kind().name(),
                    finding.rule(),
                    finding.severity().name(),
                    finding.path(),
                    finding.line(),
                    finding.message(),
                    finding.blocks(),
                    review.isCleared(finding, cleared)))
            .toList(),
        review.rules().stream()
            .map(rule ->
                new CodeReviewResponse.Rule(
                    rule.alarmId(),
                    rule.rule(),
                    rule.status().name(),
                    rule.percent(),
                    rule.covered(),
                    rule.detected(),
                    review.isCleared(rule, cleared)))
            .toList(),
        review.deletedTests(),
        review.at(),
        cleared.stream()
            .map(alarm ->
                new CodeReviewResponse.Cleared(
                    alarm.alarmId(),
                    alarm.codeVersion(),
                    alarm.summary(),
                    alarm.reason(),
                    alarm.clearedBy(),
                    alarm.at()))
            .toList(),
        view.libraries(),
        view.approvals().stream()
            .map(approval -> new CodeReviewResponse.Approval(approval.approver(), approval.at()))
            .toList(),
        view.requiredApprovals());
  }
}
