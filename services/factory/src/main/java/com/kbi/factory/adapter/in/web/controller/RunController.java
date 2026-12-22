package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.request.StartRunRequest;
import com.kbi.factory.adapter.in.web.dto.response.RunHistoryResponse;
import com.kbi.factory.adapter.in.web.dto.response.RunPageResponse;
import com.kbi.factory.adapter.in.web.dto.response.RunResponse;
import com.kbi.factory.adapter.in.web.mapping.RunWebMapper;
import com.kbi.factory.adapter.in.web.security.CallerResolver;
import com.kbi.factory.application.model.command.StartRunCommand;
import com.kbi.factory.application.model.query.ListRunsQuery;
import com.kbi.factory.application.model.query.RunHistoryQuery;
import com.kbi.factory.application.port.in.ApproveRunUseCase;
import com.kbi.factory.application.port.in.GetRunUseCase;
import com.kbi.factory.application.port.in.ListRunsUseCase;
import com.kbi.factory.application.port.in.ReadRunHistoryUseCase;
import com.kbi.factory.application.port.in.StartRunUseCase;
import com.kbi.factory.application.port.in.StopRunUseCase;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The run API of PRD-003, present only when {@code factory.features.runs} is on. */
@RestController
@RequestMapping(path = "/v1/projects/{projectId}/runs", produces = MediaType.APPLICATION_JSON_VALUE)
public class RunController {

  private final StartRunUseCase startRun;
  private final GetRunUseCase getRun;
  private final ListRunsUseCase listRuns;
  private final ReadRunHistoryUseCase readHistory;
  private final StopRunUseCase stopRun;
  private final ApproveRunUseCase approveRun;

  /** Serves the run API with the use cases. */
  public RunController(
      StartRunUseCase startRun,
      GetRunUseCase getRun,
      ListRunsUseCase listRuns,
      ReadRunHistoryUseCase readHistory,
      StopRunUseCase stopRun,
      ApproveRunUseCase approveRun) {
    this.startRun = startRun;
    this.getRun = getRun;
    this.listRuns = listRuns;
    this.readHistory = readHistory;
    this.stopRun = stopRun;
    this.approveRun = approveRun;
  }

  /** POST /v1/projects/{projectId}/runs. */
  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<RunResponse> start(
      Authentication authentication,
      @PathVariable UUID projectId,
      @Valid @RequestBody StartRunRequest request) {
    Run run =
        startRun.start(
            CallerResolver.resolve(authentication),
            new StartRunCommand(new ProjectId(projectId), request.inputVersion()));
    return ResponseEntity.created(
            URI.create("/v1/projects/" + projectId + "/runs/" + run.id().value()))
        .body(RunWebMapper.toResponse(run));
  }

  /** GET /v1/projects/{projectId}/runs. */
  @GetMapping
  public RunPageResponse list(
      Authentication authentication,
      @PathVariable UUID projectId,
      @RequestParam(defaultValue = "" + ListRunsQuery.DEFAULT_LIMIT)
          @Min(1)
          @Max(ListRunsQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 16) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    int before = cursor == null ? Integer.MAX_VALUE : number(cursor);
    return RunWebMapper.toResponse(
        listRuns.list(
            CallerResolver.resolve(authentication),
            new ListRunsQuery(new ProjectId(projectId), limit, before)));
  }

  /** GET /v1/projects/{projectId}/runs/{runId}. */
  @GetMapping("/{runId}")
  public RunResponse get(
      Authentication authentication, @PathVariable UUID projectId, @PathVariable UUID runId) {
    return RunWebMapper.toResponse(
        getRun.get(
            CallerResolver.resolve(authentication), new ProjectId(projectId), new RunId(runId)));
  }

  /** GET /v1/projects/{projectId}/runs/{runId}/history. */
  @GetMapping("/{runId}/history")
  public RunHistoryResponse history(
      Authentication authentication,
      @PathVariable UUID projectId,
      @PathVariable UUID runId,
      @RequestParam(defaultValue = "" + RunHistoryQuery.DEFAULT_LIMIT)
          @Min(1)
          @Max(RunHistoryQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 16) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    long after = cursor == null ? 0 : number(cursor);
    return RunWebMapper.toResponse(
        readHistory.history(
            CallerResolver.resolve(authentication),
            new RunHistoryQuery(new ProjectId(projectId), new RunId(runId), limit, after)));
  }

  /** POST /v1/projects/{projectId}/runs/{runId}/stop. */
  @PostMapping("/{runId}/stop")
  public RunResponse stop(
      Authentication authentication, @PathVariable UUID projectId, @PathVariable UUID runId) {
    return RunWebMapper.toResponse(
        stopRun.stop(
            CallerResolver.resolve(authentication), new ProjectId(projectId), new RunId(runId)));
  }

  /** POST /v1/projects/{projectId}/runs/{runId}/approval. */
  @PostMapping("/{runId}/approval")
  public RunResponse approve(
      Authentication authentication, @PathVariable UUID projectId, @PathVariable UUID runId) {
    return RunWebMapper.toResponse(
        approveRun.approve(
            CallerResolver.resolve(authentication), new ProjectId(projectId), new RunId(runId)));
  }

  private static int number(String cursor) {
    return RunWebMapper.toNumber(cursor)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid cursor"));
  }
}
