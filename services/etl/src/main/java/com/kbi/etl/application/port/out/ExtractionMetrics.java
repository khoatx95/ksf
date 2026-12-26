package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.SourceName;

/** The business counters of extractions. */
public interface ExtractionMetrics {

  /** Counts the records of a finished run. */
  void extracted(SourceName source, int records, int rejected);
}
