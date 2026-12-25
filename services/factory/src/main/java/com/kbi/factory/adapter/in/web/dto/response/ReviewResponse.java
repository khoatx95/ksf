package com.kbi.factory.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** Everything a person looks at before deciding on a design. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReviewResponse(
    RunResponse run,
    Design design,
    List<String> unansweredQuestions,
    List<Approval> approvals,
    int requiredApprovals,
    @Nullable Comparison approved,
    @Nullable Comparison lastReviewed,
    boolean decidable,
    @Nullable List<Breaking> againstMain) {

  /** One design version with the spec it designs. */
  public record Design(
      int version,
      int specVersion,
      String digest,
      JsonNode spec,
      String contract,
      List<Migration> migrations) {}

  /** One migration of a design. */
  public record Migration(String path, String sql) {}

  /** One person's approval. */
  public record Approval(String approver, java.time.Instant approvedAt) {}

  /** An earlier design and what the current one breaks of it. */
  public record Comparison(Design design, List<Breaking> breakingChanges) {}

  /** One breaking change. */
  public record Breaking(String location, String description) {}
}
