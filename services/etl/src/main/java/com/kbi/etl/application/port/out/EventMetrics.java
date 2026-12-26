package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.SourceName;

/** Counts events (PRD-018, Rollout and Metrics). */
public interface EventMetrics {

  /** Events of a known source were stored. */
  void received(SourceName source, int events);

  /** A request or message was refused. */
  void rejected(String reason);
}
