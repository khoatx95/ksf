package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.command.WarehouseEvent;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.domain.model.GoldTable;
import java.time.Duration;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The PostgreSQL database with the marts, used as the role that loads it (PRD-022 FR-006). */
public interface Warehouse {

  /** Adds the events; those that it has already change nothing. */
  void store(List<WarehouseEvent> events);

  /**
   * Replaces its copy of a gold table.
   *
   * @param snapshot the version of the lake; null while the lake has none, which gives an empty
   *     copy
   * @return whether the version was not there yet
   */
  boolean load(GoldTable table, @Nullable TableSnapshot snapshot);

  /** How many bytes it takes. */
  long size();

  /** Stops the queries of readers that take longer than allowed; returns how many. */
  int stopLongQueries(Duration allowed);
}
