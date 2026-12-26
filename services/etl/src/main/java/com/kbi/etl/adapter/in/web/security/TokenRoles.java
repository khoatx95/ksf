package com.kbi.etl.adapter.in.web.security;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** The roles that Keycloak grants for this service: {@code resource_access.<audience>.roles}. */
public final class TokenRoles implements Converter<Jwt, Collection<GrantedAuthority>> {

  private final String audience;

  /** Reads the roles granted for the audience. */
  public TokenRoles(String audience) {
    this.audience = audience;
  }

  @Override
  public Collection<GrantedAuthority> convert(Jwt token) {
    if (token.getClaim("resource_access") instanceof Map<?, ?> access
        && access.get(audience) instanceof Map<?, ?> client
        && client.get("roles") instanceof Collection<?> roles) {
      return roles.stream()
          .map(role ->
              new SimpleGrantedAuthority("ROLE_" + role.toString().toUpperCase(Locale.ROOT)))
          .collect(Collectors.toUnmodifiableSet());
    }
    return Set.of();
  }
}
