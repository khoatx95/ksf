package com.kbi.sandbox.application.port.out;

import java.util.UUID;

/**
 * Isolated places to build in: no secrets, no capabilities, no network but to a throwaway database
 * and the library mirror. Calls fail with {@code SandboxUnavailableException}.
 */
public interface Sandbox {

  /** A new sandbox for the build; closing it destroys it. */
  SandboxSession open(UUID buildId);

  /** Destroys what is left of earlier sandboxes of this runner. */
  void removeLeftovers();
}
