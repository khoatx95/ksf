package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.Run;

/**
 * Does the work of one factory step. It may run again for the same run after a crash, so whatever
 * it changes outside the factory must not be applied twice.
 */
public interface StepExecutor {

  /** Runs the step; an exception is a failed attempt. */
  StepOutcome execute(Run run, FactoryStep step);
}
