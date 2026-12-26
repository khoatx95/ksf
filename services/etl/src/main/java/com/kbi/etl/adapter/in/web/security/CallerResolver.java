package com.kbi.etl.adapter.in.web.security;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.domain.model.Role;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

/** Turns the authenticated request into the caller the use cases know. */
public final class CallerResolver {

  private static final String ROLE_PREFIX = "ROLE_";

  private CallerResolver() {}

  /** Who is calling and with which roles, from the validated token. */
  public static Caller resolve(Authentication authentication) {
    Set<Role> roles =
        authentication.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .flatMap(CallerResolver::role)
            .collect(Collectors.toSet());
    return new Caller(authentication.getName(), roles);
  }

  private static Stream<Role> role(@Nullable String authority) {
    return Arrays.stream(Role.values())
        .filter(role -> (ROLE_PREFIX + role.name()).equals(authority));
  }
}
