package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.domain.model.Run;

/** The work of the step that turns a run's approved design into a project (PRD-007). */
@FunctionalInterface
public interface ScaffoldWork {

  /** Scaffolds the run; it may run again for the same run after a crash. */
  StepOutcome scaffold(Run run);
}
