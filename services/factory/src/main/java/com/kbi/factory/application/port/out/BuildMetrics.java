package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.CodeReview;
import java.time.Duration;

/** The build metrics of PRD-009. */
public interface BuildMetrics {

  /** The runner ended a build. */
  void built(BuildStatus status, Duration took);

  /** A code version was reviewed: its findings and rule gaps (PRD-010). */
  void reviewed(CodeReview review);

  /** A build was lost or could not be judged. */
  void outage();
}
