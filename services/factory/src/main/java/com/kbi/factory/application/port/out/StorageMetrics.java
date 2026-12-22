package com.kbi.factory.application.port.out;

/** Business counters of the stored inputs and artifacts. */
public interface StorageMetrics {

  /** Counts a stored input version. */
  void inputVersionStored();

  /** Counts the bytes of a stored artifact. */
  void artifactStored(long bytes);
}
