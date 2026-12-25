package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;

/** Keeps the address a signed-in person can be reminded at. */
public interface RememberContactUseCase {

  /** Keeps the caller's verified address. */
  void remember(Caller caller, String email);
}
