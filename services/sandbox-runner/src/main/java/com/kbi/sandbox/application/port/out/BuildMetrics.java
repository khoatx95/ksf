package com.kbi.sandbox.application.port.out;

import com.kbi.sandbox.domain.model.BuildOutcome;
import java.time.Duration;

/** What is counted about builds. */
public interface BuildMetrics {

  /** A build ended. */
  void built(BuildOutcome outcome, Duration took);
}
