package com.kbi.factory.application.port.out;

/** Counts publishing (PRD-012). */
public interface PublishMetrics {

  /** A run's pull request holds its approved content. */
  void completed();

  /** A run went back to the agent because it conflicts with {@code main}. */
  void conflicted();
}
