package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.SourceFile;

/** Derives the API tests of a project from its approved contract (PRD-007 FR-003). */
public interface ApiTestGenerator {

  /** The test data of the contract; the same contract always gives the same file. */
  SourceFile tests(String openApi);
}
