package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.request.RecordResultRequest;
import com.kbi.factory.adapter.in.web.dto.response.ResultResponse;
import com.kbi.factory.adapter.in.web.security.CallerResolver;
import com.kbi.factory.application.model.command.ResultCommand;
import com.kbi.factory.application.port.in.RecordResultUseCase;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Merge and CI results that a person, or a pipeline with a person's token, reports (PRD-013). */
@RestController
public class RunResultController {

  private final RecordResultUseCase results;

  /** Serves results with the use case. */
  public RunResultController(RecordResultUseCase results) {
    this.results = results;
  }

  /** POST a result of the run. */
  @PostMapping(
      path = "/v1/projects/{projectId}/runs/{runId}/results",
      consumes = MediaType.APPLICATION_JSON_VALUE,
      produces = MediaType.APPLICATION_JSON_VALUE)
  public ResultResponse record(
      Authentication authentication,
      @PathVariable UUID projectId,
      @PathVariable UUID runId,
      @Valid @RequestBody RecordResultRequest request) {
    ResultCommand command = new ResultCommand(request.result(), request.check(), request.attempt());
    return new ResultResponse(
        results
            .record(
                CallerResolver.resolve(authentication),
                new ProjectId(projectId),
                new RunId(runId),
                command)
            .name());
  }
}
