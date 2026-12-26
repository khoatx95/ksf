package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.MartState;
import com.kbi.etl.domain.model.DatasetName;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** The numbers of the warehouse that alerts and boards read. */
public interface WarehouseMetrics {

  /** Events of a dataset were loaded, the oldest after this delay. */
  void loaded(DatasetName dataset, int events, Duration delay);

  /** The marts were built, or not. */
  void built(boolean isComplete);

  /** How much of its disk limit the warehouse takes; 1 is all. */
  void size(double share);

  /** The state of the marts at the time. */
  void marts(List<MartState> marts, Instant now);

  /** Queries of readers were stopped. */
  void stopped(int queries);
}
