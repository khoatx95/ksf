package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.port.out.LakehouseMetrics;
import com.kbi.etl.domain.model.DatasetName;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.List;

/** The business metrics of PRD-021, {@code kbi.etl.lakehouse.*} (DEC-013 K26 Q3). */
public final class MicrometerLakehouseMetrics implements LakehouseMetrics {

  private static final String RUNS_FAILED = "kbi.etl.lakehouse.runs-failed";
  private static final String BATCHES_REFUSED = "kbi.etl.lakehouse.batches-refused";
  private static final String DATASET = "dataset.name";

  private final MeterRegistry registry;

  /** Counts in the registry; what alerts watch begins at 0, or the first failure is no increase. */
  public MicrometerLakehouseMetrics(MeterRegistry registry, List<DatasetName> datasets) {
    this.registry = registry;
    for (DatasetName dataset : datasets) {
      count(RUNS_FAILED, dataset, 0);
      count(BATCHES_REFUSED, dataset, 0);
    }
  }

  @Override
  public void archived(DatasetName dataset, int events, Duration delay) {
    count("kbi.etl.lakehouse.events-archived", dataset, events);
    Timer.builder("kbi.etl.lakehouse.archive-delay")
        .tag(DATASET, dataset.value())
        // The target of PRD-021 NFR-002.
        .serviceLevelObjectives(Duration.ofMinutes(10))
        .register(registry)
        .record(delay);
  }

  @Override
  public void merged(DatasetName dataset, long rows, long deleted, long refused) {
    count("kbi.etl.lakehouse.rows-merged", dataset, rows);
    count("kbi.etl.lakehouse.rows-deleted", dataset, deleted);
    count("kbi.etl.lakehouse.rows-refused", dataset, refused);
  }

  @Override
  public void runRefused(DatasetName dataset) {
    count(BATCHES_REFUSED, dataset, 1);
  }

  @Override
  public void failed(DatasetName dataset) {
    count(RUNS_FAILED, dataset, 1);
  }

  private void count(String name, DatasetName dataset, long amount) {
    registry.counter(name, DATASET, dataset.value()).increment((double) amount);
  }
}
