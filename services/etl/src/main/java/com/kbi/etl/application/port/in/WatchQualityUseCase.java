package com.kbi.etl.application.port.in;

/** Looks at the state of all datasets. */
public interface WatchQualityUseCase {

  /** Looks at everything once. */
  void check();
}
