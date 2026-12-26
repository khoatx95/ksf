package com.kbi.etl.bootstrap;

import com.kbi.etl.adapter.in.web.error.ProblemAuthenticationEntryPoint;
import com.kbi.etl.adapter.in.web.error.ProblemWriter;
import com.kbi.etl.adapter.in.web.security.TokenRoles;
import com.kbi.etl.bootstrap.properties.SecurityProperties;
import java.net.MalformedURLException;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/** A stateless OAuth 2.0 resource server: every request but health needs a valid access token. */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

  @Bean
  @Order
  SecurityFilterChain apiSecurity(
      HttpSecurity http, ProblemWriter problems, SecurityProperties security) throws Exception {
    ProblemAuthenticationEntryPoint unauthenticated = new ProblemAuthenticationEntryPoint(problems);
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(new TokenRoles(security.audience()));
    // Bearer tokens only: no cookie or session authenticates a request; see CsrfProtection.
    http.csrf(CsrfProtection::forBearerTokens)
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .logout(AbstractHttpConfigurer::disable)
        .headers(headers ->
            headers.contentSecurityPolicy(
                policy -> policy.policyDirectives("default-src 'none'; frame-ancestors 'none'")))
        .requestCache(RequestCacheConfigurer::disable)
        .authorizeHttpRequests(requests ->
            requests
                .requestMatchers("/actuator/health", "/actuator/health/**")
                .permitAll()
                .anyRequest()
                .authenticated())
        .oauth2ResourceServer(server ->
            server
                .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                .authenticationEntryPoint(unauthenticated))
        .exceptionHandling(errors -> errors.authenticationEntryPoint(unauthenticated));
    return http.build();
  }

  /** Accepts the tokens of people and machine clients for this service's audience. */
  @Bean
  JwtDecoder jwtDecoder(SecurityProperties properties) throws MalformedURLException {
    return TokenDecoders.decoder(properties, properties.audience(), List.of());
  }
}
