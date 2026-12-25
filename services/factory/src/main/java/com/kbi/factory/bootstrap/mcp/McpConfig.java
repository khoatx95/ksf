package com.kbi.factory.bootstrap.mcp;

import com.kbi.factory.adapter.in.web.controller.AgentController;
import com.kbi.factory.adapter.in.web.error.AgentExceptionHandler;
import com.kbi.factory.adapter.out.client.KeycloakAgentScopes;
import com.kbi.factory.adapter.out.rules.ClasspathCodingRules;
import com.kbi.factory.application.port.in.GrantAgentAccessUseCase;
import com.kbi.factory.application.port.in.ReleaseClaimUseCase;
import com.kbi.factory.application.port.out.AgentScopes;
import com.kbi.factory.application.port.out.AuditStore;
import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.CodingRules;
import com.kbi.factory.application.port.out.InputStore;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.SubmissionChecker;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.application.service.AgentAccessService;
import com.kbi.factory.application.service.ProjectFileService;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AgentSettings;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.bootstrap.properties.SecurityProperties;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.micrometer.observation.ObservationRegistry;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Agent access to projects, present only with {@code factory.features.mcp} (PRD-004). */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("factory.features.mcp")
@EnableConfigurationProperties({McpProperties.class, IdentityProperties.class})
class McpConfig {

  private static final Duration IDENTITY_CONNECT_TIMEOUT = Duration.ofSeconds(2);
  private static final Duration IDENTITY_READ_TIMEOUT = Duration.ofSeconds(3);

  McpConfig(FeatureProperties features) {
    if (!features.runs()) {
      throw new IllegalStateException("factory.features.mcp needs factory.features.runs");
    }
  }

  @Bean
  AgentScopes agentScopes(
      IdentityProperties identity, McpProperties mcp, ObservationRegistry observations) {
    JdkClientHttpRequestFactory requests =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(IDENTITY_CONNECT_TIMEOUT).build());
    requests.setReadTimeout(IDENTITY_READ_TIMEOUT);
    // Half of at least 5 calls failed: calls are refused for 30 seconds (DEC-013 K7).
    CircuitBreaker breaker =
        CircuitBreaker.of(
            "identity-provider",
            CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .permittedNumberOfCallsInHalfOpenState(1)
                .build());
    return new KeycloakAgentScopes(
        RestClient.builder().requestFactory(requests).observationRegistry(observations).build(),
        breaker,
        new KeycloakAgentScopes.Realm(
            identity.tokenUri(),
            identity.adminUri(),
            identity.clientId(),
            identity.clientSecret(),
            mcp.agentClientId()));
  }

  @Bean
  CodingRules codingRules() {
    return new ClasspathCodingRules();
  }

  @Bean
  ProjectFileService projectFileService(
      InputStore inputs,
      SubmissionReader submissions,
      CodingRules rules,
      ObjectProvider<SubmissionChecker> checker,
      AccessPorts access,
      ScaffoldStore scaffolds,
      CodeStore code,
      MainStore mainStore) {
    return new ProjectFileService(
        inputs, submissions, rules, checker.getIfAvailable(), access, scaffolds, code, mainStore);
  }

  @Bean
  AgentAccessService agentAccessService(
      AgentScopes scopes,
      AuditStore events,
      AccessPorts access,
      AuditPorts audit,
      McpProperties mcp,
      SecurityProperties security) {
    return new AgentAccessService(
        scopes,
        events,
        access,
        audit,
        new AgentSettings(mcp.publicUrl(), mcp.agentClientId(), security.issuer()));
  }

  @Bean
  AgentController agentController(
      GrantAgentAccessUseCase grantAccess, ReleaseClaimUseCase releaseClaim) {
    return new AgentController(grantAccess, releaseClaim);
  }

  @Bean
  AgentExceptionHandler agentExceptionHandler() {
    return new AgentExceptionHandler();
  }
}
