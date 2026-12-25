package com.kbi.factory.application.port.out;

/** Counts what happens when runs return to the latest {@code main} (PRD-014). */
public interface ReturnMetrics {

  /** A run was reapplied onto {@code main} with conflicts. */
  void conflicted();
}
