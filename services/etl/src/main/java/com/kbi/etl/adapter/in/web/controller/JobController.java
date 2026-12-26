package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.request.ResetCursorRequest;
import com.kbi.etl.adapter.in.web.dto.request.SaveJobRequest;
import com.kbi.etl.adapter.in.web.dto.response.CursorResponse;
import com.kbi.etl.adapter.in.web.dto.response.JobResponse;
import com.kbi.etl.adapter.in.web.dto.response.PageResponse;
import com.kbi.etl.adapter.in.web.mapping.JobWebMapper;
import com.kbi.etl.adapter.in.web.mapping.PageWebMapper;
import com.kbi.etl.adapter.in.web.security.CallerResolver;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.port.in.ReadJobsUseCase;
import com.kbi.etl.application.port.in.ResetCursorUseCase;
import com.kbi.etl.application.port.in.SaveJobUseCase;
import com.kbi.etl.domain.model.JobName;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Jobs and their cursors (PRD-016), present only with {@code etl.features.orchestrator}. */
@RestController
@RequestMapping(path = "/v1/jobs", produces = MediaType.APPLICATION_JSON_VALUE)
public class JobController {

  private final SaveJobUseCase saveJob;
  private final ReadJobsUseCase readJobs;
  private final ResetCursorUseCase resetCursor;

  /** Serves the jobs with the use cases. */
  public JobController(
      SaveJobUseCase saveJob, ReadJobsUseCase readJobs, ResetCursorUseCase resetCursor) {
    this.saveJob = saveJob;
    this.readJobs = readJobs;
    this.resetCursor = resetCursor;
  }

  /** GET /v1/jobs. */
  @GetMapping
  public PageResponse<JobResponse> list(
      Authentication authentication,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false)
          @Size(min = 1, max = 600)
          @jakarta.validation.constraints.Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    return PageWebMapper.toResponse(
        readJobs.list(CallerResolver.resolve(authentication), PageWebMapper.query(limit, cursor)),
        JobWebMapper::toResponse);
  }

  /** GET /v1/jobs/{name}. */
  @GetMapping("/{name}")
  public JobResponse get(Authentication authentication, @PathVariable String name) {
    return JobWebMapper.toResponse(
        readJobs.read(CallerResolver.resolve(authentication), new JobName(name)));
  }

  /** PUT /v1/jobs/{name}. */
  @PutMapping(path = "/{name}", consumes = MediaType.APPLICATION_JSON_VALUE)
  public JobResponse save(
      Authentication authentication,
      @PathVariable String name,
      @Valid @RequestBody SaveJobRequest request) {
    return JobWebMapper.toResponse(
        saveJob.save(
            CallerResolver.resolve(authentication), JobWebMapper.toDefinition(name, request)));
  }

  /** GET /v1/jobs/{name}/cursor. */
  @GetMapping("/{name}/cursor")
  public CursorResponse cursor(Authentication authentication, @PathVariable String name) {
    return JobWebMapper.toResponse(
        readJobs.cursor(CallerResolver.resolve(authentication), new JobName(name)));
  }

  /** PUT /v1/jobs/{name}/cursor. */
  @PutMapping(path = "/{name}/cursor", consumes = MediaType.APPLICATION_JSON_VALUE)
  public CursorResponse resetCursor(
      Authentication authentication,
      @PathVariable String name,
      @Valid @RequestBody ResetCursorRequest request) {
    return JobWebMapper.toResponse(
        resetCursor.reset(
            CallerResolver.resolve(authentication), new JobName(name), request.position()));
  }
}
