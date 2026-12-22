package com.kbi.factory.adapter.out.metrics;

import com.kbi.factory.application.port.out.RunMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** The business counters of PRD-003, {@code kbi.factory.*} (DEC-013 K26 Q3). */
public final class MicrometerRunMetrics implements RunMetrics {

  private final Counter started;
  private final Counter retried;

  /** Registers the counters. */
  public MicrometerRunMetrics(MeterRegistry registry) {
    this.started = registry.counter("kbi.factory.runs.started");
    this.retried = registry.counter("kbi.factory.jobs.retried");
  }

  @Override
  public void runStarted() {
    started.increment();
  }

  @Override
  public void jobRetried() {
    retried.increment();
  }
}
