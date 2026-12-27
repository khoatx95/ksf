package com.kbi.etl.bootstrap.sharing;

import com.kbi.etl.bootstrap.CsrfProtection;
import com.kbi.etl.bootstrap.properties.SecurityProperties;
import java.net.URI;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

/** Lets a browser load the page of the live boards before anybody has signed in. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.dashboards-and-sharing")
class BoardSecurityConfig {

  /** Its files and settings hold no data; what it shows needs a token like every other request. */
  @Bean
  @Order(3)
  SecurityFilterChain boardSecurity(HttpSecurity http, SecurityProperties security)
      throws Exception {
    URI issuer = URI.create(security.issuer());
    String policy =
        "default-src 'none'; script-src 'self'; style-src 'self'; img-src data:; connect-src 'self'"
            + " "
            + issuer.getScheme()
            + "://"
            + issuer.getAuthority()
            + "; base-uri 'none'; form-action 'none'; frame-ancestors 'none'";
    http.securityMatcher("/boards", "/boards/**")
        .csrf(CsrfProtection::forBearerTokens)
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .logout(AbstractHttpConfigurer::disable)
        .headers(headers ->
            headers
                .contentSecurityPolicy(content -> content.policyDirectives(policy))
                .referrerPolicy(referrer ->
                    referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
        .requestCache(RequestCacheConfigurer::disable)
        .authorizeHttpRequests(requests -> requests.anyRequest().permitAll());
    return http.build();
  }
}
