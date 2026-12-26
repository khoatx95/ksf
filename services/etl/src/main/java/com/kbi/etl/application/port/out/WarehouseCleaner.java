package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.DatasetName;
import java.time.Instant;

/** Removes events from the warehouse. */
public interface WarehouseCleaner {

  /** How many events were received before the time; removes them if asked to. */
  long expire(Instant before, boolean isDeleting);

  /** How many events the dataset has; removes them if asked to. */
  long remove(DatasetName dataset, boolean isDeleting);

  /** How many events of the dataset have the value in the column; removes them if asked to. */
  long erase(DatasetName dataset, String column, String value, boolean isDeleting);
}
