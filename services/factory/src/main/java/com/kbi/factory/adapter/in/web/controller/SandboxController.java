package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.request.ClaimBuildsRequest;
import com.kbi.factory.adapter.in.web.dto.request.ReportBuildRequest;
import com.kbi.factory.adapter.in.web.dto.response.SandboxBuildResponse;
import com.kbi.factory.application.model.result.BuildAssignment;
import com.kbi.factory.application.port.in.ClaimBuildUseCase;
import com.kbi.factory.application.port.in.ReportBuildUseCase;
import com.kbi.factory.domain.model.BuildResult;
import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.Finding;
import com.kbi.factory.domain.model.FindingKind;
import com.kbi.factory.domain.model.RuleMutants;
import com.kbi.factory.domain.model.ScanReport;
import com.kbi.factory.domain.model.Severity;
import jakarta.validation.Valid;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The internal API of the sandbox runner (PRD-009 FR-007): the runner asks for builds and reports
 * them, so nothing has to call the runner, which holds the Docker socket.
 */
@RestController
@RequestMapping(path = "/v1/internal/sandbox", produces = MediaType.APPLICATION_JSON_VALUE)
public class SandboxController {

  private final ClaimBuildUseCase claimBuild;
  private final ReportBuildUseCase reportBuild;

  /** Serves the runner with the use cases. */
  public SandboxController(ClaimBuildUseCase claimBuild, ReportBuildUseCase reportBuild) {
    this.claimBuild = claimBuild;
    this.reportBuild = reportBuild;
  }

  /** POST /v1/internal/sandbox/claims: the next build, or 204 when there is none to take. */
  @PostMapping(path = "/claims", consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<SandboxBuildResponse> claim(
      @Valid @RequestBody ClaimBuildsRequest request) {
    return claimBuild
        .claim(request.holding(), request.freeSlots())
        .map(assignment -> ResponseEntity.ok(response(assignment)))
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  /** PUT /v1/internal/sandbox/builds/{buildId}/result. */
  @PutMapping(path = "/builds/{buildId}/result", consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<Void> report(
      @PathVariable UUID buildId, @Valid @RequestBody ReportBuildRequest request) {
    reportBuild.report(
        buildId,
        new BuildResult(
            BuildStatus.valueOf(request.outcome()),
            request.errors(),
            request.missingLibraries(),
            request.log()),
        scan(request.review()));
    return ResponseEntity.noContent().build();
  }

  private static SandboxBuildResponse response(BuildAssignment assignment) {
    return new SandboxBuildResponse(
        assignment.buildId(),
        assignment.files().stream()
            .map(file -> new SandboxBuildResponse.File(file.path(), file.text()))
            .toList(),
        assignment.libraries(),
        assignment.reviewRules() == null
            ? null
            : new SandboxBuildResponse.Review(assignment.reviewRules()));
  }

  private static @Nullable ScanReport scan(ReportBuildRequest.@Nullable Review review) {
    if (review == null) {
      return null;
    }
    return new ScanReport(
        review.findings().stream()
            .map(finding ->
                new Finding(
                    FindingKind.valueOf(finding.kind()),
                    finding.rule(),
                    Severity.valueOf(finding.severity()),
                    finding.path(),
                    finding.line(),
                    finding.message()))
            .toList(),
        review.rules().stream()
            .map(rule -> new RuleMutants(rule.rule(), rule.covered(), rule.detected()))
            .toList());
  }
}
