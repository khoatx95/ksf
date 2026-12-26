package com.kbi.etl.application.port.out;

import java.time.Duration;

/** Shows how the deletion goes. */
public interface DeletionMetrics {

  /** So many records expired in the store, or would have. */
  void expired(String store, long records, boolean isDeleted);

  /** Whether the last deletion in the store failed. */
  void failed(String store, boolean isFailed);

  /** A request is complete. */
  void erased();

  /** How long the oldest open request has waited; zero when there is none. */
  void waiting(Duration age);
}
