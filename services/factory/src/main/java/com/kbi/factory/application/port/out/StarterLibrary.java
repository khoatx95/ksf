package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.Scaffold;

/** The approved starters, which only a release of the factory changes (PRD-007 FR-001). */
public interface StarterLibrary {

  /** The files and the locked list of the starter that new projects get. */
  Scaffold latest();
}
