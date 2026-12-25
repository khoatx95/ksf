package com.kbi.factory.adapter.out.metrics;

import com.kbi.factory.application.port.out.WebhookMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** The counters of PRD-013, {@code kbi.factory.webhooks.*} (DEC-013 K26 Q3). */
public final class MicrometerWebhookMetrics implements WebhookMetrics {

  private final Counter received;
  private final Counter rejected;

  /** Registers the counters. */
  public MicrometerWebhookMetrics(MeterRegistry registry) {
    this.received = registry.counter("kbi.factory.webhooks.received");
    this.rejected = registry.counter("kbi.factory.webhooks.rejected");
  }

  @Override
  public void received() {
    received.increment();
  }

  @Override
  public void rejected() {
    rejected.increment();
  }
}
