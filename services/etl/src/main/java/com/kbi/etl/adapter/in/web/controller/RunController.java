package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.request.BackfillRequest;
import com.kbi.etl.adapter.in.web.dto.request.StartRunRequest;
import com.kbi.etl.adapter.in.web.dto.response.PageResponse;
import com.kbi.etl.adapter.in.web.dto.response.RunDetailsResponse;
import com.kbi.etl.adapter.in.web.dto.response.RunResponse;
import com.kbi.etl.adapter.in.web.mapping.PageWebMapper;
import com.kbi.etl.adapter.in.web.mapping.RunWebMapper;
import com.kbi.etl.adapter.in.web.security.CallerResolver;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.port.in.ChangeRunUseCase;
import com.kbi.etl.application.port.in.ReadRunsUseCase;
import com.kbi.etl.application.port.in.StartRunUseCase;
import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunEvent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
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

/** Runs of jobs (PRD-016), present only with {@code etl.features.orchestrator}. */
@RestController
@RequestMapping(path = "/v1", produces = MediaType.APPLICATION_JSON_VALUE)
public class RunController {

  private final StartRunUseCase startRun;
  private final ReadRunsUseCase readRuns;
  private final ChangeRunUseCase changeRun;

  /** Serves the runs with the use cases. */
  public RunController(
      StartRunUseCase startRun, ReadRunsUseCase readRuns, ChangeRunUseCase changeRun) {
    this.startRun = startRun;
    this.readRuns = readRuns;
    this.changeRun = changeRun;
  }

  /** POST /v1/jobs/{name}/runs. */
  @PostMapping(path = "/jobs/{name}/runs", consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<RunResponse> start(
      Authentication authentication,
      @PathVariable String name,
      @Valid @RequestBody StartRunRequest request) {
    BackfillRequest backfill = request.backfill();
    Run run =
        startRun.start(
            CallerResolver.resolve(authentication),
            new JobName(name),
            backfill == null ? null : new DateRange(backfill.from(), backfill.to()));
    return ResponseEntity.created(URI.create("/v1/runs/" + run.id()))
        .body(RunWebMapper.toResponse(run));
  }

  /** GET /v1/jobs/{name}/runs. */
  @GetMapping("/jobs/{name}/runs")
  public PageResponse<RunResponse> list(
      Authentication authentication,
      @PathVariable String name,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false)
          @Size(min = 1, max = 600)
          @jakarta.validation.constraints.Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    return PageWebMapper.toResponse(
        readRuns.list(
            CallerResolver.resolve(authentication),
            new JobName(name),
            PageWebMapper.query(limit, cursor)),
        RunWebMapper::toResponse);
  }

  /** GET /v1/runs/{id}. */
  @GetMapping("/runs/{id}")
  public RunDetailsResponse get(Authentication authentication, @PathVariable UUID id) {
    return RunWebMapper.toResponse(readRuns.read(CallerResolver.resolve(authentication), id));
  }

  /** POST /v1/runs/{id}/stop. */
  @PostMapping("/runs/{id}/stop")
  public RunResponse stop(Authentication authentication, @PathVariable UUID id) {
    return change(authentication, id, RunEvent.STOP);
  }

  /** POST /v1/runs/{id}/restart. */
  @PostMapping("/runs/{id}/restart")
  public RunResponse restart(Authentication authentication, @PathVariable UUID id) {
    return change(authentication, id, RunEvent.RESTART);
  }

  /** POST /v1/runs/{id}/abandon. */
  @PostMapping("/runs/{id}/abandon")
  public RunResponse abandon(Authentication authentication, @PathVariable UUID id) {
    return change(authentication, id, RunEvent.ABANDON);
  }

  private RunResponse change(Authentication authentication, UUID id, RunEvent event) {
    return RunWebMapper.toResponse(
        changeRun.change(CallerResolver.resolve(authentication), id, event));
  }
}
