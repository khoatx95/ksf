package com.kbi.factory.adapter.out.metrics;

import com.kbi.factory.application.port.out.PublishMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** The business counters of PRD-012, {@code kbi.factory.publishes.*} (DEC-013 K26 Q3). */
public final class MicrometerPublishMetrics implements PublishMetrics {

  private final Counter completed;
  private final Counter conflicted;

  /** Registers the counters. */
  public MicrometerPublishMetrics(MeterRegistry registry) {
    this.completed = registry.counter("kbi.factory.publishes.completed");
    this.conflicted = registry.counter("kbi.factory.publishes.conflicted");
  }

  @Override
  public void completed() {
    completed.increment();
  }

  @Override
  public void conflicted() {
    conflicted.increment();
  }
}
