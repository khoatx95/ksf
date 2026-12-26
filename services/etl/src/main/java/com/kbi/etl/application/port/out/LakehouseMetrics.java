package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.DatasetName;
import java.time.Duration;

/** The business metrics of the lakehouse. */
public interface LakehouseMetrics {

  /** Events came into the lake, the oldest this long after it was received. */
  void archived(DatasetName dataset, int events, Duration delay);

  /** Rows were written to a typed table, removed from it, or could not be typed. */
  void merged(DatasetName dataset, long rows, long deleted, long refused);

  /** The files of a run do not match their manifest. */
  void runRefused(DatasetName dataset);

  /** The transform of a dataset gave up. */
  void failed(DatasetName dataset);
}
