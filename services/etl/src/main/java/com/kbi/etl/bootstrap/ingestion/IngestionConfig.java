package com.kbi.etl.bootstrap.ingestion;

import com.kbi.etl.adapter.in.messaging.MqttSubscriber;
import com.kbi.etl.adapter.in.web.controller.EventController;
import com.kbi.etl.adapter.out.client.DnsHostInspector;
import com.kbi.etl.application.service.SourceEndpoints;
import com.kbi.etl.application.service.events.EventService;
import com.kbi.etl.application.service.events.MessageService;
import com.kbi.etl.application.service.ports.EventPorts;
import com.kbi.etl.bootstrap.CsrfProtection;
import com.kbi.etl.domain.model.AllowedHosts;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/** The ingestion of events (PRD-018). Nothing of it exists without its flag. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.event-ingestion")
class IngestionConfig {

  /** Senders have no access token: the use case checks their signature or key instead. */
  @Bean
  @Order(2)
  SecurityFilterChain eventSecurity(HttpSecurity http) throws Exception {
    http.securityMatcher("/v1/events/**")
        .csrf(CsrfProtection::forBearerTokens)
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .logout(AbstractHttpConfigurer::disable)
        .requestCache(RequestCacheConfigurer::disable)
        .authorizeHttpRequests(requests -> requests.anyRequest().permitAll());
    return http.build();
  }

  @Bean
  EventController eventController(EventPorts ports, Clock clock) {
    return new EventController(new EventService(ports, clock));
  }

  @Bean
  MqttSubscriber mqttSubscriber(
      EventPorts ports,
      AllowedHosts allowed,
      Clock clock,
      IngestionProperties properties,
      SslBundles bundles) {
    String bundle = properties.sslBundle();
    return new MqttSubscriber(
        new MessageService(ports, new SourceEndpoints(allowed, new DnsHostInspector()), clock),
        bundle == null || bundle.isEmpty()
            ? null
            : bundles.getBundle(bundle).createSslContext().getSocketFactory());
  }
}
