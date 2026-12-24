package com.kbi.factory.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A value an authenticator signs once. It registers a passkey when it has no binding, and otherwise
 * confirms exactly the decision it is bound to.
 */
public record PasskeyChallenge(
    UUID id,
    String subject,
    @Nullable DecisionBinding binding,
    Content value,
    Instant createdAt,
    Instant expiresAt) {

  /** How long a challenge is accepted, and so how old a confirmation can be (PRD-006 NFR-001). */
  public static final Duration LIFETIME = Duration.ofMinutes(5);

  /** A challenge issued now. */
  public static PasskeyChallenge issued(
      String subject, @Nullable DecisionBinding binding, Content value, Instant now) {
    return new PasskeyChallenge(
        UUID.randomUUID(), subject, binding, value, now, now.plus(LIFETIME));
  }
}
