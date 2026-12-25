package com.kbi.factory.application.port.out;

/** The business counters of runs. */
public interface RunMetrics {

  /** One run was started. */
  void runStarted();

  /** One failed job was queued again. */
  void jobRetried();

  /** One run was paused. */
  void runPaused();

  /** One claim ended because its holder was silent. */
  void claimExpired();
}
