package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.request.ClearAlarmRequest;
import com.kbi.factory.adapter.in.web.dto.response.RunResponse;
import com.kbi.factory.adapter.in.web.mapping.RunWebMapper;
import com.kbi.factory.adapter.in.web.security.CallerResolver;
import com.kbi.factory.adapter.in.web.security.ConsoleCallers;
import com.kbi.factory.application.model.command.ClearAlarmCommand;
import com.kbi.factory.application.port.in.ClearAlarmUseCase;
import com.kbi.factory.application.port.in.RedoDesignUseCase;
import com.kbi.factory.application.port.in.ResumeRunUseCase;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What a person does about a run that stopped (PRD-011), present only when {@code
 * factory.features.code-approval} is on. Only the console may do it.
 */
@RestController
@RequestMapping(
    path = "/v1/projects/{projectId}/runs/{runId}",
    produces = MediaType.APPLICATION_JSON_VALUE)
public class CodeApprovalController {

  private final ResumeRunUseCase resumeRun;
  private final RedoDesignUseCase redoDesign;
  private final ClearAlarmUseCase clearAlarm;
  private final ConsoleCallers console;

  /** Serves the actions with the use cases. */
  public CodeApprovalController(
      ResumeRunUseCase resumeRun,
      RedoDesignUseCase redoDesign,
      ClearAlarmUseCase clearAlarm,
      ConsoleCallers console) {
    this.resumeRun = resumeRun;
    this.redoDesign = redoDesign;
    this.clearAlarm = clearAlarm;
    this.console = console;
  }

  /** POST /v1/projects/{projectId}/runs/{runId}/resume. */
  @PostMapping("/resume")
  public RunResponse resume(
      Authentication authentication, @PathVariable UUID projectId, @PathVariable UUID runId) {
    console.require(authentication);
    return RunWebMapper.toResponse(
        resumeRun.resume(
            CallerResolver.resolve(authentication), new ProjectId(projectId), new RunId(runId)));
  }

  /** POST /v1/projects/{projectId}/runs/{runId}/design-redo. */
  @PostMapping("/design-redo")
  public RunResponse redo(
      Authentication authentication, @PathVariable UUID projectId, @PathVariable UUID runId) {
    console.require(authentication);
    return RunWebMapper.toResponse(
        redoDesign.redoDesign(
            CallerResolver.resolve(authentication), new ProjectId(projectId), new RunId(runId)));
  }

  /** POST /v1/projects/{projectId}/runs/{runId}/cleared-alarms. */
  @PostMapping(path = "/cleared-alarms", consumes = MediaType.APPLICATION_JSON_VALUE)
  public RunResponse clear(
      Authentication authentication,
      @PathVariable UUID projectId,
      @PathVariable UUID runId,
      @Valid @RequestBody ClearAlarmRequest request) {
    console.require(authentication);
    return RunWebMapper.toResponse(
        clearAlarm.clear(
            CallerResolver.resolve(authentication),
            new ClearAlarmCommand(
                new ProjectId(projectId), new RunId(runId), request.alarmId(), request.reason())));
  }
}
