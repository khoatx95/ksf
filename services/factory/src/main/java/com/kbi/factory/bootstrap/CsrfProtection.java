package com.kbi.factory.bootstrap;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * CSRF protection for APIs that authenticate with a bearer token. A cross-site request can only
 * ride on a credential the browser adds by itself, which is a cookie. The protection therefore
 * stays on for every state-changing request that carries a cookie and no bearer token (the resource
 * server exempts requests with a bearer token, which another site cannot add). A request with
 * neither is left to authentication, so it is answered 401 and not 403. No token is ever issued, so
 * a state-changing request that rides on a cookie is refused.
 */
public final class CsrfProtection {

  private static final RequestMatcher CARRIES_COOKIE = CsrfProtection::carriesCookie;

  private static final RequestMatcher STATE_CHANGING_WITH_COOKIE =
      new AndRequestMatcher(CsrfFilter.DEFAULT_CSRF_MATCHER, CARRIES_COOKIE);

  private CsrfProtection() {}

  private static boolean carriesCookie(HttpServletRequest request) {
    return request.getHeader(HttpHeaders.COOKIE) != null || request.getCookies() != null;
  }

  /** Keeps CSRF protection on for requests that carry a cookie only. */
  public static void forBearerTokens(CsrfConfigurer<?> csrf) {
    csrf.requireCsrfProtectionMatcher(STATE_CHANGING_WITH_COOKIE);
  }
}
