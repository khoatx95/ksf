package com.kbi.etl.adapter.in.web.security;

import com.kbi.etl.application.model.identity.DataClient;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.StringUtils;

/** Turns the authenticated request into the application that the data API knows. */
public final class DataClientResolver {

  private DataClientResolver() {}

  /** Which registered client is asking, and with which scopes, from the validated token. */
  public static DataClient resolve(Authentication authentication) {
    if (!(authentication instanceof JwtAuthenticationToken token)) {
      throw new IllegalStateException("The data API takes access tokens only");
    }
    String client = token.getToken().getClaimAsString("azp");
    String scopes = token.getToken().getClaimAsString("scope");
    return new DataClient(
        client == null ? token.getName() : client,
        scopes == null ? Set.of() : Set.of(StringUtils.tokenizeToStringArray(scopes, " ")));
  }
}
