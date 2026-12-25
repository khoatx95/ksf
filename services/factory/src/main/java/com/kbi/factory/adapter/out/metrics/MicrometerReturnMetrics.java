package com.kbi.factory.adapter.out.metrics;

import com.kbi.factory.application.port.out.ReturnMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** The business counter of PRD-014, {@code kbi.factory.returns.conflicted} (DEC-013 K26 Q3). */
public final class MicrometerReturnMetrics implements ReturnMetrics {

  private final Counter conflicted;

  /** Registers the counter. */
  public MicrometerReturnMetrics(MeterRegistry registry) {
    this.conflicted = registry.counter("kbi.factory.returns.conflicted");
  }

  @Override
  public void conflicted() {
    conflicted.increment();
  }
}
