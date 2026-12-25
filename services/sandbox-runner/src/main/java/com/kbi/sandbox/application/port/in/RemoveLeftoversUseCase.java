package com.kbi.sandbox.application.port.in;

/** Removes what a run of the service left behind when it did not end its builds. */
public interface RemoveLeftoversUseCase {

  /** Removes every sandbox of this runner. */
  void removeLeftovers();
}
