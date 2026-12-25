package com.kbi.sandbox.application.port.out;

import com.kbi.sandbox.domain.model.BuildVerdict;
import com.kbi.sandbox.domain.model.BuildWork;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/** The builds the factory wants. Calls fail with {@code SandboxUnavailableException}. */
public interface WorkQueue {

  /**
   * Tells the factory which builds this runner holds, and takes the next one when {@code freeSlots}
   * leaves room for it.
   */
  Optional<BuildWork> claim(Collection<UUID> holding, int freeSlots);

  /** Hands over the verdict; the factory ignores one it no longer waits for. */
  void report(UUID buildId, BuildVerdict verdict);
}
