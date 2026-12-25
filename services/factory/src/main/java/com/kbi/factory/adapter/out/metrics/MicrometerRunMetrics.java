package com.kbi.factory.adapter.out.metrics;

import com.kbi.factory.application.port.out.RunMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** The business counters of PRD-003 and PRD-004, {@code kbi.factory.*} (DEC-013 K26 Q3). */
public final class MicrometerRunMetrics implements RunMetrics {

  private final Counter started;
  private final Counter retried;
  private final Counter expired;
  private final Counter paused;

  /** Registers the counters. */
  public MicrometerRunMetrics(MeterRegistry registry) {
    this.started = registry.counter("kbi.factory.runs.started");
    this.retried = registry.counter("kbi.factory.jobs.retried");
    this.expired = registry.counter("kbi.factory.claims.expired");
    this.paused = registry.counter("kbi.factory.runs.paused");
  }

  @Override
  public void runStarted() {
    started.increment();
  }

  @Override
  public void jobRetried() {
    retried.increment();
  }

  @Override
  public void runPaused() {
    paused.increment();
  }

  @Override
  public void claimExpired() {
    expired.increment();
  }
}
