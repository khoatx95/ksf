package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.in.web.controller.ProjectController;
import com.kbi.factory.adapter.in.web.error.ApiExceptionHandler;
import com.kbi.factory.adapter.in.web.error.ProblemWriter;
import com.kbi.factory.adapter.in.web.filter.RequestSizeLimitFilter;
import com.kbi.factory.application.port.in.CreateProjectUseCase;
import com.kbi.factory.application.port.in.GetProjectUseCase;
import com.kbi.factory.application.port.in.ListProjectsUseCase;
import com.kbi.factory.application.port.in.SetProjectMembersUseCase;
import com.kbi.factory.application.port.in.UpdateProjectSettingsUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
class WebConfig {

  /** No request of this API comes near this size. */
  private static final int MAX_REQUEST_BYTES = 64 * 1024;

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
  ApiExceptionHandler apiExceptionHandler() {
    return new ApiExceptionHandler();
  }

  @Bean
  ProblemWriter problemWriter(JsonMapper mapper) {
    return new ProblemWriter(mapper);
  }

  /** Runs after the security chain, so only authenticated bodies are read. */
  @Bean
  FilterRegistrationBean<RequestSizeLimitFilter> requestSizeLimit(ProblemWriter writer) {
    return new FilterRegistrationBean<>(new RequestSizeLimitFilter(MAX_REQUEST_BYTES, writer));
  }
}
