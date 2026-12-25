package com.kbi.factory.application.port.out;

/** What is counted about webhooks (PRD-013). */
public interface WebhookMetrics {

  /** A webhook with a valid signature arrived. */
  void received();

  /** A webhook without a valid signature was refused. */
  void rejected();
}
