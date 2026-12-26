package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.port.out.ExtractionMetrics;
import com.kbi.etl.domain.model.SourceName;
import io.micrometer.core.instrument.MeterRegistry;

/** The business counters of PRD-017, {@code kbi.etl.extractions.*} (DEC-013 K26 Q3). */
public final class MicrometerExtractionMetrics implements ExtractionMetrics {

  private final MeterRegistry registry;

  /** Counts in the registry. */
  public MicrometerExtractionMetrics(MeterRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void extracted(SourceName source, int records, int rejected) {
    registry
        .counter("kbi.etl.extractions.records", "source.name", source.value())
        .increment(records);
    registry
        .counter("kbi.etl.extractions.rejected", "source.name", source.value())
        .increment(rejected);
  }
}
