package com.kbi.factory.adapter.out.metrics;

import com.kbi.factory.application.port.out.ProjectMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** The business counters of PRD-001, {@code kbi.factory.*} (DEC-013 K26 Q3). */
public final class MicrometerProjectMetrics implements ProjectMetrics {

  private final Counter created;
  private final Counter denied;

  /** Registers the counters. */
  public MicrometerProjectMetrics(MeterRegistry registry) {
    this.created = registry.counter("kbi.factory.projects.created");
    this.denied = registry.counter("kbi.factory.access.denied");
  }

  @Override
  public void projectCreated() {
    created.increment();
  }

  @Override
  public void accessDenied() {
    denied.increment();
  }
}
