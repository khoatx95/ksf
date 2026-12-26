package com.kbi.etl.application.port.in;

/** Keeps an eye on the warehouse (PRD-022 FR-007). */
public interface WatchWarehouseUseCase {

  /** Measures its size and the age of its marts, and stops queries that take too long. */
  void check();
}
