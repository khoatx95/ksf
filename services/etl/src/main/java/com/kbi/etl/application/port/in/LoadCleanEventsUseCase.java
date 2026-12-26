package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.command.WarehouseEvent;
import com.kbi.etl.domain.model.DatasetName;
import java.util.List;
import java.util.Set;

/** Brings clean events into the warehouse (PRD-022 FR-001). */
public interface LoadCleanEventsUseCase {

  /** The datasets whose clean events are loaded. */
  Set<DatasetName> datasets();

  /** Stores the events, each once, also when it is called again with the same ones. */
  void load(List<WarehouseEvent> events);
}
