package com.kbi.factory.adapter.out.metrics;

import com.kbi.factory.application.port.out.ScaffoldMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** The scaffold metric of PRD-007. */
public final class MicrometerScaffoldMetrics implements ScaffoldMetrics {

  private final Counter created;

  /** Registers the counter. */
  public MicrometerScaffoldMetrics(MeterRegistry registry) {
    this.created = registry.counter("kbi.factory.scaffolds.created");
  }

  @Override
  public void scaffoldCreated() {
    created.increment();
  }
}
