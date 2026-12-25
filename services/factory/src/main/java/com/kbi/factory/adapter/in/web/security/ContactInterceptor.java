package com.kbi.factory.adapter.in.web.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kbi.factory.application.port.in.RememberContactUseCase;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Keeps the address that a signed-in person's token names as verified, for reminders (PRD-011). One
 * that is unchanged is written at most once an hour on each instance.
 */
public final class ContactInterceptor implements HandlerInterceptor {

  private final RememberContactUseCase contacts;
  private final Cache<String, String> seen =
      Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(Duration.ofHours(1)).build();

  /** Keeps addresses with the use case. */
  public ContactInterceptor(RememberContactUseCase contacts) {
    this.contacts = contacts;
  }

  @Override
  public boolean preHandle(
      HttpServletRequest request, HttpServletResponse response, Object handler) {
    if (SecurityContextHolder.getContext().getAuthentication()
        instanceof JwtAuthenticationToken token) {
      String email = token.getToken().getClaimAsString("email");
      Boolean verified = token.getToken().getClaimAsBoolean("email_verified");
      if (email != null && Boolean.TRUE.equals(verified)) {
        String subject = token.getName();
        if (!email.equals(seen.getIfPresent(subject))) {
          contacts.remember(CallerResolver.resolve(token), email);
          seen.put(subject, email);
        }
      }
    }
    return true;
  }
}
