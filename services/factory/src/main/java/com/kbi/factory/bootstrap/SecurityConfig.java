package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.in.web.error.ProblemAuthenticationEntryPoint;
import com.kbi.factory.adapter.in.web.error.ProblemWriter;
import com.kbi.factory.bootstrap.properties.SecurityProperties;
import java.net.MalformedURLException;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/** A stateless OAuth 2.0 resource server: every request but health needs a valid access token. */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

  /** Every request that no other chain serves; agent tokens are refused here. */
  @Bean
  @Order
  SecurityFilterChain apiSecurity(HttpSecurity http, ProblemWriter problems) throws Exception {
    ProblemAuthenticationEntryPoint unauthenticated = new ProblemAuthenticationEntryPoint(problems);
    // Bearer tokens only: no cookie or session authenticates a request, so CSRF does not apply.
    http.csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .logout(AbstractHttpConfigurer::disable)
        .requestCache(RequestCacheConfigurer::disable)
        .authorizeHttpRequests(requests ->
            requests
                .requestMatchers("/actuator/health", "/actuator/health/**")
                .permitAll()
                .anyRequest()
                .authenticated())
        .oauth2ResourceServer(server ->
            server.jwt(Customizer.withDefaults()).authenticationEntryPoint(unauthenticated))
        .exceptionHandling(errors -> errors.authenticationEntryPoint(unauthenticated));
    return http.build();
  }

  /** Accepts the tokens of people: those for the REST API's audience. */
  @Bean
  JwtDecoder jwtDecoder(SecurityProperties properties) throws MalformedURLException {
    return TokenDecoders.decoder(properties, properties.audience(), List.of());
  }
}
