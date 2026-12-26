package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.port.out.StreamMetrics;
import com.kbi.etl.domain.model.DatasetName;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;

/** The business metrics of PRD-019, {@code kbi.etl.stream.*} (DEC-013 K26 Q3). */
public final class MicrometerStreamMetrics implements StreamMetrics {

  private static final String DATASET = "dataset.name";

  /** The objective of PRD-019 NFR-001. */
  private static final Duration OBJECTIVE = Duration.ofSeconds(5);

  /** The objective of PRD-020 NFR-001, which ends before the event is clean. */
  private static final Duration CAPTURE_OBJECTIVE = Duration.ofSeconds(10);

  private final MeterRegistry registry;

  /** Counts in the registry. */
  public MicrometerStreamMetrics(MeterRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void processed(DatasetName dataset, Duration delay) {
    registry.counter("kbi.etl.stream.processed", DATASET, dataset.value()).increment();
    Timer.builder("kbi.etl.stream.delay")
        .description("From the ingestion of an event until it is clean")
        .serviceLevelObjectives(OBJECTIVE)
        .register(registry)
        .record(delay);
  }

  @Override
  public void changed(DatasetName dataset, String operation, Duration lag) {
    registry
        .counter("kbi.etl.cdc.changes", DATASET, dataset.value(), "operation", operation)
        .increment();
    Timer.builder("kbi.etl.cdc.lag")
        .description("From the commit in the source database until the change is clean")
        .serviceLevelObjectives(CAPTURE_OBJECTIVE)
        .register(registry)
        .record(lag);
  }

  @Override
  public void repeated(DatasetName dataset) {
    registry.counter("kbi.etl.stream.repeated", DATASET, dataset.value()).increment();
  }

  @Override
  public void deadLettered(DatasetName dataset, String code) {
    registry
        .counter("kbi.etl.stream.dead-lettered", DATASET, dataset.value(), "reason", code)
        .increment();
  }

  @Override
  public void referenceMissing(DatasetName dataset) {
    registry.counter("kbi.etl.stream.reference-missing", DATASET, dataset.value()).increment();
  }
}
