package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.in.web.controller.SandboxController;
import com.kbi.factory.adapter.in.web.error.ProblemAuthenticationEntryPoint;
import com.kbi.factory.adapter.in.web.error.ProblemWriter;
import com.kbi.factory.adapter.out.metrics.MicrometerBuildMetrics;
import com.kbi.factory.adapter.out.persistence.adapter.BuildQueueAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.BuildStoreAdapter;
import com.kbi.factory.adapter.out.persistence.repository.CodeBuildRepository;
import com.kbi.factory.adapter.out.persistence.repository.SandboxRunnerRepository;
import com.kbi.factory.application.port.out.BuildStore;
import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.service.BuildReportService;
import com.kbi.factory.application.service.BuildStep;
import com.kbi.factory.application.service.SandboxWorkService;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.BuildPorts;
import com.kbi.factory.application.service.ports.BuildSettings;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.bootstrap.properties.SandboxProperties;
import com.kbi.factory.bootstrap.properties.SecurityProperties;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.List;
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
 * too, for runs that wait for one; the API of the runner and the report exist only with the flag.
 */
@Configuration(proxyBeanMethods = false)
class SandboxConfig {

  SandboxConfig(FeatureProperties features) {
    // Only submitted code is built.
    if (features.sandbox() && !features.codeSubmission()) {
      throw new IllegalStateException(
          "factory.features.sandbox needs factory.features.code-submission");
    }
  }

  @Bean
  BuildPorts buildPorts(
      CodeBuildRepository builds,
      SandboxRunnerRepository runner,
      CodeStore code,
      ScaffoldStore scaffolds,
      MeterRegistry registry,
      PlatformTransactionManager transactionManager) {
    TransactionTemplate transactions = new TransactionTemplate(transactionManager);
    return new BuildPorts(
        new BuildStoreAdapter(builds, runner, transactions),
        new BuildQueueAdapter(builds, runner, transactions),
        code,
        scaffolds,
        new MicrometerBuildMetrics(registry));
  }

  @Bean
  BuildStore buildStore(BuildPorts ports) {
    return ports.builds();
  }

  @Bean
  BuildStep buildStep(BuildPorts ports, SandboxProperties sandbox, Clock clock) {
    return new BuildStep(
        ports,
        new BuildSettings(
            sandbox.pollDelay(),
            sandbox.lostAfter(),
            sandbox.longestBuild(),
            sandbox.outageLimit(),
            sandbox.retryDelay()),
        clock);
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.sandbox")
  SandboxWorkService sandboxWork(BuildPorts ports, Clock clock) {
    return new SandboxWorkService(ports, clock);
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.sandbox")
  BuildReportService buildReport(AccessPorts access, BuildStore builds) {
    return new BuildReportService(access, builds);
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
