package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.BuildStatus;
import java.time.Duration;

/** The build metrics of PRD-009. */
public interface BuildMetrics {

  /** The runner ended a build. */
  void built(BuildStatus status, Duration took);

  /** A build was lost or could not be judged. */
  void outage();
}
