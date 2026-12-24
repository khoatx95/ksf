package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.in.web.error.ProblemAuthenticationEntryPoint;
import com.kbi.factory.adapter.in.web.error.ProblemWriter;
import com.kbi.factory.bootstrap.properties.SecurityProperties;
import java.net.MalformedURLException;
import java.net.URI;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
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
  SecurityFilterChain apiSecurity(
      HttpSecurity http, ProblemWriter problems, SecurityProperties security) throws Exception {
    ProblemAuthenticationEntryPoint unauthenticated = new ProblemAuthenticationEntryPoint(problems);
    // Bearer tokens only: no cookie or session authenticates a request; see CsrfProtection.
    http.csrf(CsrfProtection::forBearerTokens)
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .logout(AbstractHttpConfigurer::disable)
        .headers(headers ->
            headers.contentSecurityPolicy(
                policy -> policy.policyDirectives(contentSecurityPolicy(security))))
        .requestCache(RequestCacheConfigurer::disable)
        .authorizeHttpRequests(requests ->
            requests
                .requestMatchers("/actuator/health", "/actuator/health/**")
                .permitAll()
                // The files of the console hold nothing secret; its API calls carry a token.
                .requestMatchers(HttpMethod.GET, "/console", "/console/**")
                .permitAll()
                .anyRequest()
                .authenticated())
        .oauth2ResourceServer(server ->
            server.jwt(Customizer.withDefaults()).authenticationEntryPoint(unauthenticated))
        .exceptionHandling(errors -> errors.authenticationEntryPoint(unauthenticated));
    return http.build();
  }

  /** Only our own scripts and styles, and calls to this service and its sign-on provider. */
  private static String contentSecurityPolicy(SecurityProperties security) {
    URI issuer = URI.create(security.issuer());
    String provider = issuer.getScheme() + "://" + issuer.getRawAuthority();
    return "default-src 'self'; connect-src 'self' "
        + provider
        + "; object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'";
  }

  /** Accepts the tokens of people: those for the REST API's audience. */
  @Bean
  JwtDecoder jwtDecoder(SecurityProperties properties) throws MalformedURLException {
    return TokenDecoders.decoder(properties, properties.audience(), List.of());
  }
}
