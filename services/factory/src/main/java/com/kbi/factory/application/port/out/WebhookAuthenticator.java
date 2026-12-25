package com.kbi.factory.application.port.out;

import org.jspecify.annotations.Nullable;

/** Tells a webhook of the Git host from anyone else's request (PRD-013 FR-001). */
public interface WebhookAuthenticator {

  /** Whether {@code signature} is the Git host's signature of the body. */
  boolean signs(byte[] body, @Nullable String signature);
}
