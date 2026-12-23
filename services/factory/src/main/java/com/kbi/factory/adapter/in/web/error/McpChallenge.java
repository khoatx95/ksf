package com.kbi.factory.adapter.in.web.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * Refuses a request to an MCP server and tells the client where to learn how to get a token (RFC
 * 9728) and which scope binds it to the project.
 */
public final class McpChallenge implements AuthenticationEntryPoint, AccessDeniedHandler {

  private static final Logger LOG = LoggerFactory.getLogger(McpChallenge.class);

  private static final Pattern SERVER =
      Pattern.compile("/mcp/projects/([0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12})");

  private final String publicUrl;
  private final ProblemWriter writer;

  /** Refers clients to the metadata below {@code publicUrl}. */
  public McpChallenge(String publicUrl, ProblemWriter writer) {
    this.publicUrl = publicUrl;
    this.writer = writer;
  }

  @Override
  public void commence(
      HttpServletRequest request, HttpServletResponse response, AuthenticationException failure)
      throws IOException {
    record("authentication_failed", request);
    String error =
        request.getHeader(HttpHeaders.AUTHORIZATION) == null ? "" : "error=\"invalid_token\", ";
    challenge(request, response, error);
    writer.write(
        response, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "A valid access token is required");
  }

  @Override
  public void handle(
      HttpServletRequest request, HttpServletResponse response, AccessDeniedException failure)
      throws IOException {
    record("access_denied", request);
    challenge(request, response, "error=\"insufficient_scope\", ");
    writer.write(
        response,
        HttpStatus.FORBIDDEN,
        "ACCESS_DENIED",
        "The token does not give access to this project");
  }

  private void challenge(HttpServletRequest request, HttpServletResponse response, String error) {
    Matcher server = SERVER.matcher(request.getRequestURI());
    String parameters =
        server.matches()
            ? error
                + "resource_metadata=\""
                + publicUrl
                + "/.well-known/oauth-protected-resource"
                + request.getRequestURI()
                + "\", scope=\"openid project:"
                + server.group(1)
                + "\""
            : error.replace(", ", "");
    response.setHeader(HttpHeaders.WWW_AUTHENTICATE, ("Bearer " + parameters).strip());
  }

  private static void record(String event, HttpServletRequest request) {
    // Neither the credential nor the reason it failed is logged or returned.
    LOG.atInfo()
        .addKeyValue("security.event", event)
        .addKeyValue("http.request.method", request.getMethod())
        .addKeyValue("url.path", request.getRequestURI())
        .log("security event");
  }
}
