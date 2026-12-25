package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.request.ApprovalRequest;
import com.kbi.factory.adapter.in.web.dto.request.DecisionChallengeRequest;
import com.kbi.factory.adapter.in.web.dto.request.RejectionRequest;
import com.kbi.factory.adapter.in.web.dto.response.DecisionOptionsResponse;
import com.kbi.factory.adapter.in.web.dto.response.DecisionResponse;
import com.kbi.factory.adapter.in.web.dto.response.ReviewResponse;
import com.kbi.factory.adapter.in.web.mapping.DecisionWebMapper;
import com.kbi.factory.adapter.in.web.security.CallerResolver;
import com.kbi.factory.adapter.in.web.security.ConsoleCallers;
import com.kbi.factory.application.model.command.ApproveCommand;
import com.kbi.factory.application.model.command.DecisionChallengeCommand;
import com.kbi.factory.application.model.command.RejectCommand;
import com.kbi.factory.application.model.result.DecisionOptions;
import com.kbi.factory.application.port.in.ApproveRunUseCase;
import com.kbi.factory.application.port.in.RejectRunUseCase;
import com.kbi.factory.application.port.in.ReviewDesignUseCase;
import com.kbi.factory.application.port.in.StartDecisionUseCase;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.Decision;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The review and decisions of PRD-006, present only when {@code factory.features.console} is on.
 */
@RestController
@RequestMapping(
    path = "/v1/projects/{projectId}/runs/{runId}",
    produces = MediaType.APPLICATION_JSON_VALUE)
public class DecisionController {

  private final ReviewDesignUseCase reviewDesign;
  private final StartDecisionUseCase startDecision;
  private final ApproveRunUseCase approveRun;
  private final RejectRunUseCase rejectRun;
  private final ConsoleCallers console;

  /** Serves the review and decision API with the use cases. */
  public DecisionController(
      ReviewDesignUseCase reviewDesign,
      StartDecisionUseCase startDecision,
      ApproveRunUseCase approveRun,
      RejectRunUseCase rejectRun,
      ConsoleCallers console) {
    this.reviewDesign = reviewDesign;
    this.startDecision = startDecision;
    this.approveRun = approveRun;
    this.rejectRun = rejectRun;
    this.console = console;
  }

  /** GET /v1/projects/{projectId}/runs/{runId}/review. */
  @GetMapping("/review")
  public ReviewResponse review(
      Authentication authentication, @PathVariable UUID projectId, @PathVariable UUID runId) {
    return DecisionWebMapper.toResponse(
        reviewDesign.review(
            CallerResolver.resolve(authentication), new ProjectId(projectId), new RunId(runId)));
  }

  /** POST /v1/projects/{projectId}/runs/{runId}/decision-challenges. */
  @PostMapping(path = "/decision-challenges", consumes = MediaType.APPLICATION_JSON_VALUE)
  public DecisionOptionsResponse startDecision(
      Authentication authentication,
      @PathVariable UUID projectId,
      @PathVariable UUID runId,
      @Valid @RequestBody DecisionChallengeRequest request) {
    console.require(authentication);
    DecisionOptions options =
        startDecision.startDecision(
            CallerResolver.resolve(authentication),
            new DecisionChallengeCommand(
                new ProjectId(projectId),
                new RunId(runId),
                Decision.valueOf(request.decision()),
                new ContentDigest(request.digest())));
    return new DecisionOptionsResponse(
        options.challengeId(),
        DecisionWebMapper.encode(options.challenge()),
        options.relyingPartyId(),
        options.allowed().stream().map(DecisionWebMapper::encode).toList());
  }

  /** POST /v1/projects/{projectId}/runs/{runId}/approval. */
  @PostMapping(path = "/approval", consumes = MediaType.APPLICATION_JSON_VALUE)
  public DecisionResponse approve(
      Authentication authentication,
      @PathVariable UUID projectId,
      @PathVariable UUID runId,
      @Valid @RequestBody ApprovalRequest request) {
    console.require(authentication);
    return DecisionWebMapper.toResponse(
        approveRun.approve(
            CallerResolver.resolve(authentication),
            new ApproveCommand(
                new ProjectId(projectId),
                new RunId(runId),
                new ContentDigest(request.digest()),
                request.challengeId(),
                DecisionWebMapper.toAssertion(request.assertion()))));
  }

  /** POST /v1/projects/{projectId}/runs/{runId}/rejection. */
  @PostMapping(path = "/rejection", consumes = MediaType.APPLICATION_JSON_VALUE)
  public DecisionResponse reject(
      Authentication authentication,
      @PathVariable UUID projectId,
      @PathVariable UUID runId,
      @Valid @RequestBody RejectionRequest request) {
    console.require(authentication);
    return DecisionWebMapper.toResponse(
        rejectRun.reject(
            CallerResolver.resolve(authentication),
            new RejectCommand(
                new ProjectId(projectId),
                new RunId(runId),
                new ContentDigest(request.digest()),
                request.reason(),
                request.challengeId(),
                DecisionWebMapper.toAssertion(request.assertion()),
                Boolean.TRUE.equals(request.designWrong()))));
  }
}
