package com.kbi.factory.bootstrap.mcp;

import com.kbi.factory.adapter.in.mcp.CodeTools;
import com.kbi.factory.adapter.in.mcp.FactoryResources;
import com.kbi.factory.adapter.in.mcp.FactoryTools;
import com.kbi.factory.adapter.in.mcp.FactoryUseCases;
import com.kbi.factory.adapter.in.mcp.McpCallContext;
import com.kbi.factory.adapter.in.mcp.SubmissionTools;
import com.kbi.factory.adapter.in.web.error.ProblemWriter;
import com.kbi.factory.adapter.in.web.filter.RateLimitFilter;
import com.kbi.factory.application.port.in.GetRunUseCase;
import com.kbi.factory.application.port.in.GetTaskUseCase;
import com.kbi.factory.application.port.in.ReadBuildUseCase;
import com.kbi.factory.application.port.in.ReadProjectFilesUseCase;
import com.kbi.factory.application.port.in.ReadReviewUseCase;
import com.kbi.factory.application.port.in.ReadRunHistoryUseCase;
import com.kbi.factory.application.port.in.RenewClaimsUseCase;
import com.kbi.factory.application.port.in.ReportProblemUseCase;
import com.kbi.factory.application.port.in.StartRunUseCase;
import com.kbi.factory.application.port.in.SubmitCodeUseCase;
import com.kbi.factory.application.port.in.SubmitDesignUseCase;
import com.kbi.factory.application.port.in.SubmitSpecUseCase;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import io.github.bucket4j.TimeMeter;
import io.micrometer.core.instrument.MeterRegistry;
import io.modelcontextprotocol.modern.server.feature.McpSyncTool;
import io.modelcontextprotocol.server.McpTransportContextExtractor;
import io.modelcontextprotocol.server.transport.DefaultServerTransportSecurityValidator;
import io.modelcontextprotocol.server.transport.ServerHttpHeaderValidator;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.mcp.modern.SyncResourceRegistration;
import org.springframework.ai.mcp.modern.SyncResourceTemplateRegistration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.ServerRequest;
import tools.jackson.databind.json.JsonMapper;

/** The MCP server and its limit, present only with {@code factory.features.mcp} (PRD-004). */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("factory.features.mcp")
class McpServerConfig {

  /** Before the security chain, so requests without a token are limited as well. */
  private static final int RATE_LIMIT_ORDER = -150;

  @Bean
  FilterRegistrationBean<RateLimitFilter> mcpRateLimit(McpProperties mcp, ProblemWriter writer) {
    FilterRegistrationBean<RateLimitFilter> registration =
        new FilterRegistrationBean<>(
            new RateLimitFilter(mcp.requestsPerMinute(), TimeMeter.SYSTEM_NANOTIME, writer));
    registration.addUrlPatterns("/mcp/*");
    registration.setOrder(RATE_LIMIT_ORDER);
    return registration;
  }

  @Bean
  McpCallContext mcpCallContext(MeterRegistry registry) {
    return new McpCallContext(registry);
  }

  @Bean
  McpTransportContextExtractor<ServerRequest> mcpContextExtractor() {
    return McpCallContext.extractor();
  }

  /** A browser page on another origin cannot call the server; agents send no origin. */
  @Bean
  ServerHttpHeaderValidator mcpOriginValidator(McpProperties mcp) {
    URI url = URI.create(mcp.publicUrl());
    return DefaultServerTransportSecurityValidator.builder()
        .allowedOrigin(url.getScheme() + "://" + url.getAuthority())
        .build();
  }

  @Bean
  FactoryUseCases factoryUseCases(
      StartRunUseCase startRun,
      GetTaskUseCase getTask,
      ReadProjectFilesUseCase readFiles,
      GetRunUseCase getRun,
      ReadRunHistoryUseCase readHistory,
      ReportProblemUseCase reportProblem,
      RenewClaimsUseCase renewClaims) {
    return new FactoryUseCases(
        startRun, getTask, readFiles, getRun, readHistory, reportProblem, renewClaims);
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.design-stages")
  SubmissionTools submissionTools(
      SubmitSpecUseCase submitSpec,
      SubmitDesignUseCase submitDesign,
      RenewClaimsUseCase renewClaims,
      McpCallContext calls,
      JsonMapper mapper) {
    return new SubmissionTools(submitSpec, submitDesign, renewClaims, calls, mapper);
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.code-submission")
  CodeTools codeTools(
      SubmitCodeUseCase submitCode,
      RenewClaimsUseCase renewClaims,
      McpCallContext calls,
      JsonMapper mapper,
      FeatureProperties features) {
    return new CodeTools(submitCode, renewClaims, calls, mapper, features.sandbox());
  }

  @Bean
  List<McpSyncTool> factoryTools(
      FactoryUseCases useCases,
      McpCallContext calls,
      JsonMapper mapper,
      ObjectProvider<SubmissionTools> submissions,
      ObjectProvider<CodeTools> code,
      ObjectProvider<ReadBuildUseCase> builds,
      ObjectProvider<ReadReviewUseCase> reviews,
      FeatureProperties features) {
    FactoryTools factory =
        new FactoryTools(
            useCases,
            calls,
            mapper,
            features.designStages(),
            builds.getIfAvailable(),
            features.review() ? reviews.getIfAvailable() : null);
    List<McpSyncTool> tools = new ArrayList<>(factory.tools());
    submissions.ifAvailable(found -> tools.addAll(found.tools()));
    code.ifAvailable(found -> tools.addAll(found.tools()));
    return List.copyOf(tools);
  }

  @Bean
  List<SyncResourceRegistration> factoryResources(
      FactoryUseCases useCases, McpCallContext calls, FeatureProperties features) {
    return new FactoryResources(useCases, calls, features.designStages()).resources();
  }

  @Bean
  List<SyncResourceTemplateRegistration> factoryResourceTemplates(
      FactoryUseCases useCases, McpCallContext calls, FeatureProperties features) {
    return new FactoryResources(useCases, calls, features.designStages()).templates();
  }
}
