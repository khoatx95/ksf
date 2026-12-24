package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.ScaffoldFile;

/** Derives the API tests of a project from its approved contract (PRD-007 FR-003). */
public interface ApiTestGenerator {

  /** The test data of the contract; the same contract always gives the same file. */
  ScaffoldFile tests(String openApi);
}
