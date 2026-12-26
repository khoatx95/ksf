package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.port.out.EventMetrics;
import com.kbi.etl.domain.model.SourceName;
import io.micrometer.core.instrument.MeterRegistry;

/** The business counters of PRD-018, {@code kbi.etl.events.*} (DEC-013 K26 Q3). */
public final class MicrometerEventMetrics implements EventMetrics {

  private final MeterRegistry registry;

  /** Counts in the registry. */
  public MicrometerEventMetrics(MeterRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void received(SourceName source, int events) {
    registry.counter("kbi.etl.events.received", "source.name", source.value()).increment(events);
  }

  @Override
  public void rejected(String reason) {
    registry.counter("kbi.etl.events.rejected", "reason", reason).increment();
  }
}
