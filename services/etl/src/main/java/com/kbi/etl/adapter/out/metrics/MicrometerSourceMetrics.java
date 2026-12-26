package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.port.out.SourceMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** The business counters of PRD-015, {@code kbi.etl.sources.*} (DEC-013 K26 Q3). */
public final class MicrometerSourceMetrics implements SourceMetrics {

  private final Counter registered;
  private final Counter disabled;

  /** Registers the counters. */
  public MicrometerSourceMetrics(MeterRegistry registry) {
    this.registered = registry.counter("kbi.etl.sources.registered");
    this.disabled = registry.counter("kbi.etl.sources.disabled");
  }

  @Override
  public void registered() {
    registered.increment();
  }

  @Override
  public void disabled() {
    disabled.increment();
  }
}
