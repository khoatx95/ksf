package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.DatasetName;

/** Counts what the data API is asked. */
public interface ServingMetrics {

  /** A client got a page of a dataset. */
  void read(DatasetName dataset, String client);

  /** A request was refused for the reason, a word. */
  void refused(String reason);
}
