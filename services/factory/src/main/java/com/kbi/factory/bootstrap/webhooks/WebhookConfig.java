package com.kbi.factory.bootstrap.webhooks;

import com.kbi.factory.adapter.in.web.controller.GitHubWebhookController;
import com.kbi.factory.adapter.in.web.error.ProblemWriter;
import com.kbi.factory.adapter.in.web.filter.RateLimitFilter;
import com.kbi.factory.adapter.out.crypto.HmacWebhookAuthenticator;
import com.kbi.factory.adapter.out.metrics.MicrometerWebhookMetrics;
import com.kbi.factory.application.port.in.ReceiveWebhookUseCase;
import com.kbi.factory.application.port.out.PublicationWatch;
import com.kbi.factory.application.port.out.WebhookMetrics;
import com.kbi.factory.application.service.WebhookService;
import com.kbi.factory.bootstrap.CsrfProtection;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import io.github.bucket4j.TimeMeter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.ObjectMapper;

/**
 * The webhook endpoint of PRD-013. Nothing of it exists without the flag, which needs publishing.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("factory.features.webhooks")
@EnableConfigurationProperties(WebhookProperties.class)
class WebhookConfig {

  /** Before the security chain, so unsigned requests are limited as well. */
  private static final int RATE_LIMIT_ORDER = -150;

  WebhookConfig(FeatureProperties features) {
    if (!features.publish()) {
      throw new IllegalStateException("factory.features.webhooks needs factory.features.publish");
    }
  }

  @Bean
  WebhookMetrics webhookMetrics(MeterRegistry registry) {
    return new MicrometerWebhookMetrics(registry);
  }

  @Bean
  ReceiveWebhookUseCase receiveWebhook(
      PublicationWatch watch, WebhookMetrics metrics, WebhookProperties properties, Clock clock) {
    return new WebhookService(
        new HmacWebhookAuthenticator(properties.requiredSecret()), watch, metrics, clock);
  }

  @Bean
  GitHubWebhookController gitHubWebhookController(
      ReceiveWebhookUseCase webhooks, ObjectMapper json) {
    return new GitHubWebhookController(webhooks, json);
  }

  /** GitHub has no token of the factory's: the controller checks the signature instead. */
  @Bean
  @Order(2)
  SecurityFilterChain webhookSecurity(HttpSecurity http) throws Exception {
    http.securityMatcher("/v1/webhooks/**")
        .csrf(CsrfProtection::forBearerTokens)
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .logout(AbstractHttpConfigurer::disable)
        .requestCache(RequestCacheConfigurer::disable)
        .authorizeHttpRequests(requests -> requests.anyRequest().permitAll());
    return http.build();
  }

  @Bean
  FilterRegistrationBean<RateLimitFilter> webhookRateLimit(
      WebhookProperties properties, ProblemWriter writer) {
    FilterRegistrationBean<RateLimitFilter> registration =
        new FilterRegistrationBean<>(
            new RateLimitFilter(properties.requestsPerMinute(), TimeMeter.SYSTEM_NANOTIME, writer));
    registration.addUrlPatterns("/v1/webhooks/*");
    registration.setOrder(RATE_LIMIT_ORDER);
    return registration;
  }
}
