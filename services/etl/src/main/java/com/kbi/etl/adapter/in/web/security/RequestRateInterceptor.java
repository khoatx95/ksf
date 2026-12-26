package com.kbi.etl.adapter.in.web.security;

import com.kbi.etl.application.port.in.AdmitQueryUseCase;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.web.servlet.HandlerInterceptor;

/** Counts each request to the data API before anything else looks at it (PRD-024 NFR-003). */
public final class RequestRateInterceptor implements HandlerInterceptor {

  private final AdmitQueryUseCase admit;

  /** Counts with the use case. */
  public RequestRateInterceptor(AdmitQueryUseCase admit) {
    this.admit = admit;
  }

  @Override
  public boolean preHandle(
      HttpServletRequest request, HttpServletResponse response, Object handler) {
    if (request.getUserPrincipal() instanceof Authentication authentication) {
      admit.admit(DataClientResolver.resolve(authentication));
    }
    return true;
  }
}
