package com.kbi.factory.application.port.out;

/** The business counters of decisions (PRD-006). */
public interface DecisionMetrics {

  /** A version got all its approvals. */
  void approvalGranted();

  /** A version was rejected. */
  void rejected();

  /** One false alarm was cleared. */
  void alarmCleared();
}
