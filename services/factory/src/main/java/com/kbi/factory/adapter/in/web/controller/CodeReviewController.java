package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.response.CodeReviewResponse;
import com.kbi.factory.adapter.in.web.mapping.CodeReviewWebMapper;
import com.kbi.factory.adapter.in.web.security.CallerResolver;
import com.kbi.factory.application.port.in.ReadReviewUseCase;
import com.kbi.factory.domain.exception.ReviewNotFoundException;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The automated review of PRD-010, present only when {@code factory.features.review} is on. */
@RestController
@RequestMapping(
    path = "/v1/projects/{projectId}/runs/{runId}/code-review",
    produces = MediaType.APPLICATION_JSON_VALUE)
public class CodeReviewController {

  private final ReadReviewUseCase readReview;

  /** Serves reviews with the use case. */
  public CodeReviewController(ReadReviewUseCase readReview) {
    this.readReview = readReview;
  }

  /** GET /v1/projects/{projectId}/runs/{runId}/code-review: the latest review of the run. */
  @GetMapping
  public CodeReviewResponse review(
      Authentication authentication, @PathVariable UUID projectId, @PathVariable UUID runId) {
    return readReview
        .review(CallerResolver.resolve(authentication), new ProjectId(projectId), new RunId(runId))
        .map(CodeReviewWebMapper::toResponse)
        .orElseThrow(ReviewNotFoundException::new);
  }
}
