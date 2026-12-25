package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.domain.model.Run;

/** The step that delivers what a person approved. */
public interface DeliveryWork {

  /** Delivers the run's approved content and decides how the run goes on. */
  StepOutcome deliver(Run run);
}
