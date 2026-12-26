package com.kbi.etl.application.port.out;

/** Counts changes of the registry. */
public interface SourceMetrics {

  /** A source was registered. */
  void registered();

  /** A source was disabled. */
  void disabled();
}
