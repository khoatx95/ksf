package com.kbi.etl.application.port.out;

/** Counts the shares. */
public interface ShareMetrics {

  /** The shares as they are now, and how many recipients could not get their rights. */
  void shares(int active, int revoked, int failed);
}
