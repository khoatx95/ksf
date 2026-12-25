package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.domain.model.Run;

/** The step that has the sandbox build a run's code (PRD-009). */
public interface CodeBuilding {

  /** Looks at the run's build and decides how the run goes on. */
  StepOutcome build(Run run);
}
