package com.kbi.etl.application.port.in;

import com.kbi.etl.domain.model.DatasetName;
import java.time.Instant;
import java.util.Set;

/** Follows the clean events for the live boards (PRD-026 FR-003). */
public interface CountLiveEventsUseCase {

  /** The datasets with a board. */
  Set<DatasetName> datasets();

  /** An event that was received at the time. */
  void count(DatasetName dataset, Instant receivedAt);
}
