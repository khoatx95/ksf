package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.PasskeyId;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** Removes a passkey of the caller (PRD-006 FR-009). */
public interface RemovePasskeyUseCase {

  /** Removes it, for a person who signed in recently. */
  void remove(Caller caller, PasskeyId id, @Nullable Instant authenticatedAt);
}
