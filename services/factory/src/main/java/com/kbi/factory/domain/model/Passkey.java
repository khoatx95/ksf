package com.kbi.factory.domain.model;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * The public part of a passkey of one person (PRD-006 FR-009). The private key never leaves the
 * person's authenticator.
 *
 * @param credentialId the identifier the authenticator gave the credential
 * @param publicKey the credential's public key, in COSE form
 * @param signCount the authenticator's use counter, which detects a cloned one; 0 if it has none
 */
public record Passkey(
    PasskeyId id,
    String subject,
    String name,
    Content credentialId,
    Content publicKey,
    long signCount,
    Instant createdAt,
    @Nullable Instant lastUsedAt) {

  /** The most passkeys one person has at a time. */
  public static final int MAX_PER_PERSON = 10;

  /** The longest name of a passkey. */
  public static final int MAX_NAME_LENGTH = 100;
}
