package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.RunId;
import java.util.Optional;

/** What bringing a paused run back changes (PRD-011 FR-004). */
public interface RecoveryStore {

  /** The factory step of the run's latest job; empty while it never had one. */
  Optional<FactoryStep> lastStep(RunId runId);

  /** Applies the change and forgets the failed attempts of the run's steps, as one transaction. */
  void resume(RunChangeCommand change);

  /**
   * Does what {@link #resume} does and also removes the run's project, so that a design can be
   * submitted again. Code versions, builds, reviews and decisions stay; versions up to now no
   * longer count as the run's code.
   */
  void redoDesign(RunChangeCommand change);
}
