package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.in.web.error.ProblemAuthenticationEntryPoint;
import com.kbi.factory.adapter.in.web.error.ProblemWriter;
import com.kbi.factory.bootstrap.properties.SecurityProperties;
import com.kbi.factory.domain.model.Member;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.net.MalformedURLException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/** A stateless OAuth 2.0 resource server: every request but health needs a valid access token. */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

  private static final int KEY_CONNECT_TIMEOUT_MILLIS = 2000;
  private static final int KEY_READ_TIMEOUT_MILLIS = 3000;
  private static final int KEY_SET_MAX_BYTES = 64 * 1024;

  @Bean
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

  /** Accepts only RS256 tokens of the configured issuer and audience that carry an expiry. */
  @Bean
  JwtDecoder jwtDecoder(SecurityProperties properties) throws MalformedURLException {
    // Keys are cached and refetched when an unknown key ID appears; a slow provider cannot hang
    // a request (STD-REL-01).
    JWKSource<SecurityContext> keys =
        JWKSourceBuilder.create(
                URI.create(properties.jwkSetUri()).toURL(),
                new DefaultResourceRetriever(
                    KEY_CONNECT_TIMEOUT_MILLIS, KEY_READ_TIMEOUT_MILLIS, KEY_SET_MAX_BYTES))
            .build();
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withJwkSource(keys).jwsAlgorithm(SignatureAlgorithm.RS256).build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(properties.issuer()),
            new JwtClaimValidator<List<String>>(
                JwtClaimNames.AUD,
                audience -> audience != null && audience.contains(properties.audience())),
            new JwtClaimValidator<Instant>(JwtClaimNames.EXP, Objects::nonNull),
            new JwtClaimValidator<String>(JwtClaimNames.SUB, SecurityConfig::usableSubject)));
    return decoder;
  }

  private static boolean usableSubject(@Nullable String subject) {
    return subject != null && !subject.isBlank() && subject.length() <= Member.MAX_SUBJECT_LENGTH;
  }
}
