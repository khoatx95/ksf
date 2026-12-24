package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.PasskeyRegistrationOptions;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** Issues the challenge that registers a passkey (PRD-006 FR-009). */
public interface StartPasskeyRegistrationUseCase {

  /** A new challenge, for a person who signed in recently. */
  PasskeyRegistrationOptions startRegistration(Caller caller, @Nullable Instant authenticatedAt);
}
