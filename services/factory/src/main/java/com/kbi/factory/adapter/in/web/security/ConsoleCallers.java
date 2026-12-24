package com.kbi.factory.adapter.in.web.security;

import com.kbi.factory.domain.exception.OperationNotPermittedException;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * What only the web console may do (PRD-006 FR-004): passkeys and decisions accept tokens issued to
 * the console's client only, so no token of the command line, of a script or of an agent works.
 */
public final class ConsoleCallers {

  private final String clientId;

  /** Accepts the console's client. */
  public ConsoleCallers(String clientId) {
    this.clientId = clientId;
  }

  /** Refuses a token that was not issued to the console. */
  public void require(Authentication authentication) {
    if (!(authentication instanceof JwtAuthenticationToken token)
        || !clientId.equals(token.getToken().getClaimAsString("azp"))) {
      throw new OperationNotPermittedException();
    }
  }

  /** When the person of a console token last signed in; null when the token does not say. */
  public @Nullable Instant authenticatedAt(Authentication authentication) {
    require(authentication);
    return ((JwtAuthenticationToken) authentication).getToken().getClaimAsInstant("auth_time");
  }
}
