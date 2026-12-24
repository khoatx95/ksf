package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.RegisterPasskeyCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.Passkey;

/** Stores a passkey the caller created (PRD-006 FR-009). */
public interface RegisterPasskeyUseCase {

  /** The stored passkey. */
  Passkey register(Caller caller, RegisterPasskeyCommand command);
}
