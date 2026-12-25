package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.in.web.controller.CodeReviewController;
import com.kbi.factory.adapter.in.web.controller.SandboxController;
import com.kbi.factory.adapter.in.web.error.ProblemAuthenticationEntryPoint;
import com.kbi.factory.adapter.in.web.error.ProblemWriter;
import com.kbi.factory.adapter.out.metrics.MicrometerBuildMetrics;
import com.kbi.factory.adapter.out.persistence.adapter.BuildQueueAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.BuildStoreAdapter;
import com.kbi.factory.adapter.out.persistence.repository.ClearedAlarmRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeBuildRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeReviewRepository;
import com.kbi.factory.adapter.out.persistence.repository.SandboxRunnerRepository;
import com.kbi.factory.application.port.out.BuildStore;
import com.kbi.factory.application.port.out.CodeDecisionStore;
import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.service.BuildReportService;
import com.kbi.factory.application.service.BuildStep;
import com.kbi.factory.application.service.CodeReviewer;
import com.kbi.factory.application.service.SandboxWorkService;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.BuildPorts;
import com.kbi.factory.application.service.ports.BuildSettings;
import com.kbi.factory.application.service.ports.SubmissionPorts;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.bootstrap.properties.SandboxProperties;
import com.kbi.factory.bootstrap.properties.SecurityProperties;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Builds in the sandbox (PRD-009). The step that looks after a build is there with the flag off
 * too, for runs that wait for one; the API of the runner and the report exist only with the flag. A
 * passing build is reviewed, and its review read, only with the review flag of PRD-010.
 */
@Configuration(proxyBeanMethods = false)
class SandboxConfig {

  SandboxConfig(FeatureProperties features) {
    // Only submitted code is built.
    if (features.sandbox() && !features.codeSubmission()) {
      throw new IllegalStateException(
          "factory.features.sandbox needs factory.features.code-submission");
    }
    if (features.review() && !features.sandbox()) {
      throw new IllegalStateException("factory.features.review needs factory.features.sandbox");
    }
  }

  @Bean
  BuildPorts buildPorts(
      CodeBuildRepository builds,
      CodeReviewRepository reviews,
      SandboxRunnerRepository runner,
      ClearedAlarmRepository alarms,
      CodeStore code,
      ScaffoldStore scaffolds,
      MeterRegistry registry,
      PlatformTransactionManager transactionManager) {
    TransactionTemplate transactions = new TransactionTemplate(transactionManager);
    return new BuildPorts(
        new BuildStoreAdapter(builds, reviews, runner, alarms, transactions),
        new BuildQueueAdapter(builds, reviews, runner, transactions),
        code,
        scaffolds,
        new MicrometerBuildMetrics(registry));
  }

  @Bean
  BuildStore buildStore(BuildPorts ports) {
    return ports.builds();
  }

  @Bean
  BuildStep buildStep(
      BuildPorts ports, SandboxProperties sandbox, FeatureProperties features, Clock clock) {
    return new BuildStep(
        ports,
        new BuildSettings(
            sandbox.pollDelay(),
            sandbox.lostAfter(),
            sandbox.longestBuild(),
            sandbox.outageLimit(),
            sandbox.retryDelay(),
            features.review(),
            features.codeApproval()),
        clock);
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.sandbox")
  SandboxWorkService sandboxWork(
      BuildPorts ports,
      FeatureProperties features,
      ObjectProvider<SubmissionPorts> submissions,
      MainStore mainStore,
      Clock clock) {
    CodeReviewer reviewer = null;
    if (features.review()) {
      // Review needs the sandbox, which needs code submission and so design stages.
      SubmissionPorts specs = submissions.getObject();
      reviewer =
          new CodeReviewer(
              ports.code(), ports.scaffolds(), specs.versions(), specs.checker(), mainStore);
    }
    return new SandboxWorkService(ports, clock, reviewer);
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.sandbox")
  BuildReportService buildReport(
      AccessPorts access,
      BuildStore builds,
      CodeStore code,
      ObjectProvider<CodeDecisionStore> decisions) {
    return new BuildReportService(access, builds, code, decisions.getIfAvailable());
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.review")
  CodeReviewController codeReviewController(BuildReportService reports) {
    return new CodeReviewController(reports);
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.sandbox")
  SandboxController sandboxController(SandboxWorkService work) {
    return new SandboxController(work, work);
  }

  /** The runner's API takes only the tokens that are meant for it, and no person's. */
  @Bean
  @Order(0)
  @ConditionalOnBooleanProperty("factory.features.sandbox")
  SecurityFilterChain sandboxSecurity(
      HttpSecurity http,
      ProblemWriter problems,
      SecurityProperties security,
      SandboxProperties sandbox)
      throws Exception {
    ProblemAuthenticationEntryPoint unauthenticated = new ProblemAuthenticationEntryPoint(problems);
    JwtDecoder runner = TokenDecoders.decoder(security, sandbox.audience(), List.of());
    http.securityMatcher("/v1/internal/**")
        .csrf(CsrfProtection::forBearerTokens)
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .logout(AbstractHttpConfigurer::disable)
        .requestCache(RequestCacheConfigurer::disable)
        .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
        .oauth2ResourceServer(server ->
            server.jwt(jwt -> jwt.decoder(runner)).authenticationEntryPoint(unauthenticated))
        .exceptionHandling(errors -> errors.authenticationEntryPoint(unauthenticated));
    return http.build();
  }
}
