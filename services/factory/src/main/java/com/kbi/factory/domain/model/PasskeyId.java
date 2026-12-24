package com.kbi.factory.domain.model;

import java.util.UUID;

/** Identifies a registered passkey. */
public record PasskeyId(UUID value) {

  /** A new random identifier. */
  public static PasskeyId random() {
    return new PasskeyId(UUID.randomUUID());
  }
}
