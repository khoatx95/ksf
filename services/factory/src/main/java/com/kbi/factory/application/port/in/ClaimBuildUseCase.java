package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.result.BuildAssignment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Gives the sandbox runner its work (PRD-009 FR-007). */
public interface ClaimBuildUseCase {

  /**
   * Records that the runner is alive and holds these builds, and hands it the oldest waiting build
   * when it has a free slot.
   */
  Optional<BuildAssignment> claim(List<UUID> holding, int freeSlots);
}
