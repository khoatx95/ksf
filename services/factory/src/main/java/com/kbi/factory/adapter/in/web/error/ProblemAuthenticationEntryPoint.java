package com.kbi.factory.adapter.in.web.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/** Answers a request without a valid access token and records the security event. */
public final class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint {

  private static final Logger LOG = LoggerFactory.getLogger(ProblemAuthenticationEntryPoint.class);

  private final ProblemWriter writer;

  /** Answers unauthenticated requests with a problem. */
  public ProblemAuthenticationEntryPoint(ProblemWriter writer) {
    this.writer = writer;
  }

  @Override
  public void commence(
      HttpServletRequest request, HttpServletResponse response, AuthenticationException failure)
      throws IOException {
    // Neither the credential nor the reason it failed is logged or returned.
    LOG.atInfo()
        .addKeyValue("security.event", "authentication_failed")
        .addKeyValue("http.request.method", request.getMethod())
        .addKeyValue("url.path", request.getRequestURI())
        .log("security event");
    response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
    writer.write(
        response, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "A valid access token is required");
  }
}
