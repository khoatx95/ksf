package com.kbi.etl.adapter.in.web.error;

import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Writes the security events of the log (DEC-013 K6). */
final class SecurityEvents {

  private static final Logger LOG = LoggerFactory.getLogger(SecurityEvents.class);

  private SecurityEvents() {}

  /** Records who tried what; never a credential. */
  static void record(String event, HttpServletRequest request) {
    Principal principal = request.getUserPrincipal();
    LOG.atInfo()
        .addKeyValue("security.event", event)
        .addKeyValue("user.id", principal == null ? "" : principal.getName())
        .addKeyValue("http.request.method", request.getMethod())
        .addKeyValue("url.path", request.getRequestURI())
        .log("security event");
  }
}
