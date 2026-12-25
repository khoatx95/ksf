package com.kbi.factory.adapter.out.persistence.mapping;

import com.kbi.factory.adapter.out.persistence.entity.CodeReviewEntity;
import com.kbi.factory.adapter.out.persistence.entity.ReviewContent;
import com.kbi.factory.adapter.out.persistence.entity.ReviewSubject;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.Finding;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RuleScore;
import com.kbi.factory.domain.model.RunId;
import java.util.List;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Reviews to rows and back; their lists are stored as JSON. */
public final class ReviewMapper {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final TypeReference<List<Finding>> FINDINGS = new TypeReference<>() {};
  private static final TypeReference<List<RuleScore>> RULES = new TypeReference<>() {};
  private static final TypeReference<List<String>> NAMES = new TypeReference<>() {};

  private ReviewMapper() {}

  /** The row of a review. */
  public static CodeReviewEntity toRow(CodeReview review, String actor) {
    return new CodeReviewEntity(
        review.buildId(),
        new ReviewSubject(
            review.projectId().value(),
            review.runId().value(),
            review.codeVersion(),
            review.treeDigest().value(),
            review.blocks()),
        new ReviewContent(
            JSON.writeValueAsString(review.findings()),
            JSON.writeValueAsString(review.rules()),
            JSON.writeValueAsString(review.deletedTests())),
        review.at(),
        actor);
  }

  /** The review of a row. */
  public static CodeReview toReview(CodeReviewEntity row) {
    return new CodeReview(
        row.getId(),
        new ProjectId(row.getProjectId()),
        new RunId(row.getRunId()),
        row.getVersionNumber(),
        new ContentDigest(row.getTreeSha256()),
        JSON.readValue(row.getFindings(), FINDINGS),
        JSON.readValue(row.getRules(), RULES),
        JSON.readValue(row.getDeletedTests(), NAMES),
        row.getCreatedAt());
  }
}
