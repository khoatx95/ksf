package com.kbi.factory.adapter.in.web.mapping;

import com.kbi.factory.adapter.in.web.dto.response.CodeReviewResponse;
import com.kbi.factory.domain.model.CodeReview;

/** Code reviews to their responses. */
public final class CodeReviewWebMapper {

  private CodeReviewWebMapper() {}

  /** The response for a review. */
  public static CodeReviewResponse toResponse(CodeReview review) {
    return new CodeReviewResponse(
        review.codeVersion(),
        review.treeDigest().value(),
        review.blocks(),
        review.findings().stream()
            .map(finding ->
                new CodeReviewResponse.Finding(
                    finding.kind().name(),
                    finding.rule(),
                    finding.severity().name(),
                    finding.path(),
                    finding.line(),
                    finding.message(),
                    finding.blocks()))
            .toList(),
        review.rules().stream()
            .map(rule ->
                new CodeReviewResponse.Rule(
                    rule.rule(),
                    rule.status().name(),
                    rule.percent(),
                    rule.covered(),
                    rule.detected()))
            .toList(),
        review.deletedTests(),
        review.at());
  }
}
