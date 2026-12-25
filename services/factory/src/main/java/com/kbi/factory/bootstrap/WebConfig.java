package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.in.web.controller.InputController;
import com.kbi.factory.adapter.in.web.controller.ProjectController;
import com.kbi.factory.adapter.in.web.controller.RunController;
import com.kbi.factory.adapter.in.web.error.ApiExceptionHandler;
import com.kbi.factory.adapter.in.web.error.InputExceptionHandler;
import com.kbi.factory.adapter.in.web.error.ProblemWriter;
import com.kbi.factory.adapter.in.web.error.RunExceptionHandler;
import com.kbi.factory.adapter.in.web.filter.RequestSizeLimitFilter;
import com.kbi.factory.application.port.in.CreateProjectUseCase;
import com.kbi.factory.application.port.in.GetProjectUseCase;
import com.kbi.factory.application.port.in.GetRunUseCase;
import com.kbi.factory.application.port.in.ListInputsUseCase;
import com.kbi.factory.application.port.in.ListProjectsUseCase;
import com.kbi.factory.application.port.in.ListRunsUseCase;
import com.kbi.factory.application.port.in.ReadInputUseCase;
import com.kbi.factory.application.port.in.ReadRunHistoryUseCase;
import com.kbi.factory.application.port.in.SetProjectMembersUseCase;
import com.kbi.factory.application.port.in.StartRunUseCase;
import com.kbi.factory.application.port.in.StopRunUseCase;
import com.kbi.factory.application.port.in.SubmitInputUseCase;
import com.kbi.factory.application.port.in.UpdateProjectSettingsUseCase;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.bootstrap.properties.StorageProperties;
import com.kbi.factory.bootstrap.properties.SubmissionProperties;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
class WebConfig {

  /** No request of this API comes near this size, except the submission of an input. */
  private static final int MAX_REQUEST_BYTES = 64 * 1024;

  /** GitHub sends the whole of a pull request with each event about it. */
  private static final int MAX_WEBHOOK_BYTES = 512 * 1024;

  /** One part of a code submission (PRD-008 NFR-001). */
  private static final int MAX_CODE_PART_BYTES = 1024 * 1024;

  /** A build's verdict with the end of its log (PRD-009). */
  private static final int MAX_REPORT_BYTES = 4 * 1024 * 1024;

  private static final Pattern INPUT_SUBMISSION = Pattern.compile("/v1/projects/[^/]+/inputs");

  @Bean
  @ConditionalOnBooleanProperty("factory.features.projects")
  ProjectController projectController(
      CreateProjectUseCase createProject,
      GetProjectUseCase getProject,
      ListProjectsUseCase listProjects,
      UpdateProjectSettingsUseCase updateSettings,
      SetProjectMembersUseCase setMembers) {
    return new ProjectController(
        createProject, getProject, listProjects, updateSettings, setMembers);
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.specs")
  InputController inputController(
      SubmitInputUseCase submitInput, ListInputsUseCase listInputs, ReadInputUseCase readInput) {
    return new InputController(submitInput, listInputs, readInput);
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.runs")
  RunController runController(
      StartRunUseCase startRun,
      GetRunUseCase getRun,
      ListRunsUseCase listRuns,
      ReadRunHistoryUseCase readHistory,
      StopRunUseCase stopRun) {
    return new RunController(startRun, getRun, listRuns, readHistory, stopRun);
  }

  @Bean
  RunExceptionHandler runExceptionHandler() {
    return new RunExceptionHandler();
  }

  @Bean
  ApiExceptionHandler apiExceptionHandler() {
    return new ApiExceptionHandler();
  }

  @Bean
  InputExceptionHandler inputExceptionHandler() {
    return new InputExceptionHandler();
  }

  @Bean
  ProblemWriter problemWriter(JsonMapper mapper) {
    return new ProblemWriter(mapper);
  }

  /** Runs after the security chain, so only authenticated bodies are read. */
  @Bean
  FilterRegistrationBean<RequestSizeLimitFilter> requestSizeLimit(
      ProblemWriter writer,
      StorageProperties storage,
      SubmissionProperties submissions,
      FeatureProperties features) {
    int maxInputBytes = storage.maxInputBytes();
    // A submission travels as JSON strings, whose escapes can double its size.
    int largestSubmission =
        Math.max(
            features.designStages() ? submissions.maxBytes() : 0,
            features.codeSubmission() ? MAX_CODE_PART_BYTES : 0);
    int maxMcpBytes = 2 * largestSubmission + MAX_REQUEST_BYTES;
    return new FilterRegistrationBean<>(
        new RequestSizeLimitFilter(
            request -> {
              if (request.getRequestURI().startsWith("/mcp/")) {
                return maxMcpBytes;
              }
              if (request.getRequestURI().startsWith("/v1/webhooks/")) {
                return MAX_WEBHOOK_BYTES;
              }
              // Only the sandbox runner reaches these, after its token was checked.
              if (request.getRequestURI().startsWith("/v1/internal/sandbox/builds/")) {
                return MAX_REPORT_BYTES;
              }
              return "POST".equals(request.getMethod())
                      && INPUT_SUBMISSION.matcher(request.getRequestURI()).matches()
                  ? maxInputBytes
                  : MAX_REQUEST_BYTES;
            },
            writer));
  }
}
