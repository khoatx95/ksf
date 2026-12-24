package com.kbi.factory.bootstrap.mcp;

import com.kbi.factory.adapter.in.web.error.McpChallenge;
import com.kbi.factory.adapter.in.web.error.ProblemWriter;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.in.GetProjectUseCase;
import com.kbi.factory.bootstrap.CsrfProtection;
import com.kbi.factory.bootstrap.TokenDecoders;
import com.kbi.factory.bootstrap.properties.SecurityProperties;
import com.kbi.factory.domain.exception.ProjectNotFoundException;
import com.kbi.factory.domain.model.ProjectId;
import java.net.MalformedURLException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;

/**
 * The security of the MCP servers: only an agent token bound to the project of the URL, of a member
 * of that project, gets through. People's tokens have another audience and are refused.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("factory.features.mcp")
class McpSecurityConfig {

  /** The scope that binds a token to one project (DEC-020). */
  private static final Pattern PROJECT_SCOPE =
      Pattern.compile("project:([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})");

  private static final Pattern SERVER_PATH = Pattern.compile("/mcp/projects/([0-9a-fA-F-]{36})");

  @Bean
  @Order(1)
  SecurityFilterChain mcpSecurity(
      HttpSecurity http,
      McpProperties mcp,
      SecurityProperties security,
      GetProjectUseCase projects,
      ProblemWriter problems)
      throws Exception {
    McpChallenge challenge = new McpChallenge(mcp.publicUrl(), problems);
    // Bearer tokens only: no cookie or session authenticates a request; see CsrfProtection.
    http.securityMatcher("/mcp/**", "/.well-known/oauth-protected-resource/**")
        .csrf(CsrfProtection::forBearerTokens)
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .logout(AbstractHttpConfigurer::disable)
        .requestCache(RequestCacheConfigurer::disable)
        .authorizeHttpRequests(requests ->
            requests
                .requestMatchers("/.well-known/oauth-protected-resource/**")
                .permitAll()
                .requestMatchers("/mcp/projects/{projectId}")
                .access((authentication, context) ->
                    new AuthorizationDecision(
                        mayUse(
                            authentication.get(),
                            context.getVariables().get("projectId"),
                            projects)))
                .anyRequest()
                .denyAll())
        .oauth2ResourceServer(server ->
            server
                .jwt(jwt ->
                    jwt.decoder(agentTokens(mcp, security))
                        .jwtAuthenticationConverter(token -> agent(token)))
                // RFC 9728 (PRD-004 FR-010): where to get a token and for which scope.
                .protectedResourceMetadata(metadata ->
                    metadata.protectedResourceMetadataCustomizer(
                        builder -> builder.claims(claims -> describe(claims, mcp, security))))
                .authenticationEntryPoint(challenge)
                .accessDeniedHandler(challenge))
        .exceptionHandling(
            errors -> errors.authenticationEntryPoint(challenge).accessDeniedHandler(challenge));
    return http.build();
  }

  /**
   * Describes the MCP server below the configured public URL: the framework derives the resource
   * from the request's host, which the client controls.
   */
  private static void describe(
      Map<String, Object> claims, McpProperties mcp, SecurityProperties security) {
    String path = URI.create(String.valueOf(claims.get("resource"))).getPath();
    claims.put("resource", mcp.publicUrl() + path);
    claims.put("authorization_servers", List.of(security.issuer()));
    claims.put("bearer_methods_supported", List.of("header"));
    Matcher server = SERVER_PATH.matcher(path);
    if (server.matches()) {
      claims.put("scopes_supported", List.of("openid", "project:" + server.group(1)));
    }
    claims.remove("tls_client_certificate_bound_access_tokens");
  }

  private static JwtDecoder agentTokens(McpProperties mcp, SecurityProperties security) {
    try {
      return TokenDecoders.decoder(
          security,
          mcp.audience(),
          List.of(shortLived(mcp.maxTokenLifetime()), boundToOneProject()));
    } catch (MalformedURLException e) {
      throw new IllegalStateException("factory.security.jwk-set-uri is not a URL", e);
    }
  }

  private static OAuth2TokenValidator<Jwt> shortLived(Duration longest) {
    return token -> {
      Instant issued = token.getIssuedAt();
      Instant expires = token.getExpiresAt();
      return issued != null
              && expires != null
              && Duration.between(issued, expires).compareTo(longest) <= 0
          ? OAuth2TokenValidatorResult.success()
          : refused("The token lives too long");
    };
  }

  private static OAuth2TokenValidator<Jwt> boundToOneProject() {
    return token ->
        projectScopes(token).size() == 1
            ? OAuth2TokenValidatorResult.success()
            : refused("The token is not bound to one project");
  }

  private static OAuth2TokenValidatorResult refused(String reason) {
    return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", reason, null));
  }

  private static List<String> projectScopes(Jwt token) {
    String scope = token.getClaimAsString("scope");
    return scope == null
        ? List.of()
        : Arrays.stream(scope.split(" "))
            .filter(value -> PROJECT_SCOPE.matcher(value).matches())
            .toList();
  }

  private static PreAuthenticatedAuthenticationToken agent(Jwt token) {
    String subject = Objects.requireNonNull(token.getSubject());
    String scope = projectScopes(token).get(0);
    String session = token.getClaimAsString("sid");
    AgentCaller agent =
        new AgentCaller(
            new Caller(subject),
            new ProjectId(UUID.fromString(scope.substring(scope.indexOf(':') + 1))),
            session == null || session.length() > 255 ? subject : session);
    return new PreAuthenticatedAuthenticationToken(agent, token, List.of());
  }

  /** The token's project is the one in the URL, and the person still belongs to it. */
  private static boolean mayUse(
      @Nullable Authentication authentication,
      @Nullable String project,
      GetProjectUseCase projects) {
    if (authentication == null
        || !(authentication.getPrincipal() instanceof AgentCaller agent)
        || !agent.projectId().value().toString().equals(project)) {
      return false;
    }
    try {
      projects.get(agent.caller(), agent.projectId());
      return true;
    } catch (ProjectNotFoundException e) {
      return false;
    }
  }
}
