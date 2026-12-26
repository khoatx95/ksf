package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.SourceName;

/** The metrics of the capture. */
public interface CaptureMetrics {

  /** Whether a source should be read at the moment and is not. */
  void down(SourceName source, boolean isDown);

  /** How many bytes of its log a source database keeps for the capture. */
  void retained(SourceName source, long bytes);
}
