package com.kbi.factory.adapter.in.web.security;

import com.kbi.factory.application.model.identity.Caller;
import org.springframework.security.core.Authentication;

/** Turns the authenticated request into the caller the use cases know. */
public final class CallerResolver {

  private CallerResolver() {}

  /** Who is calling, from the validated token. */
  public static Caller resolve(Authentication authentication) {
    return new Caller(authentication.getName());
  }
}
