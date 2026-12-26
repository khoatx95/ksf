package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.model.result.MartState;
import com.kbi.etl.application.port.out.WarehouseMetrics;
import com.kbi.etl.domain.model.DatasetName;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/** Counts what the warehouse takes, and shows the state of its marts. */
public final class MicrometerWarehouseMetrics implements WarehouseMetrics {

  private static final String DATASET = "dataset.name";
  private static final String MART = "mart.name";

  private final MeterRegistry registry;
  private final MultiGauge overdue;
  private final MultiGauge refused;
  private final AtomicReference<Double> size = new AtomicReference<>(0.0);

  /** Counts in the registry. */
  public MicrometerWarehouseMetrics(MeterRegistry registry) {
    this.registry = registry;
    this.overdue = MultiGauge.builder("kbi.etl.warehouse.mart-overdue").register(registry);
    this.refused = MultiGauge.builder("kbi.etl.warehouse.mart-refused").register(registry);
    Gauge.builder("kbi.etl.warehouse.disk-used-ratio", size, AtomicReference::get)
        .register(registry);
  }

  @Override
  public void loaded(DatasetName dataset, int events, Duration delay) {
    registry
        .counter("kbi.etl.warehouse.rows-loaded", DATASET, dataset.value())
        .increment((double) events);
    Timer.builder("kbi.etl.warehouse.load-delay")
        .tag(DATASET, dataset.value())
        // The target of PRD-022 NFR-001.
        .serviceLevelObjectives(Duration.ofMinutes(1))
        .register(registry)
        .record(delay);
  }

  @Override
  public void built(boolean isComplete) {
    registry
        .counter("kbi.etl.warehouse.dbt-runs", "outcome", isComplete ? "complete" : "failed")
        .increment();
  }

  @Override
  public void size(double share) {
    size.set(share);
  }

  @Override
  public void marts(List<MartState> marts, Instant now) {
    overdue.register(rows(marts, mart -> mart.isOverdue(now)), true);
    refused.register(rows(marts, mart -> !mart.failures().isEmpty()), true);
  }

  private static List<MultiGauge.Row<?>> rows(List<MartState> marts, Predicate<MartState> isTrue) {
    return marts.stream()
        .<MultiGauge.Row<?>>map(mart ->
            MultiGauge.Row.of(
                Tags.of(MART, mart.name(), "owner.name", mart.owner()), isTrue.test(mart) ? 1 : 0))
        .toList();
  }

  @Override
  public void stopped(int queries) {
    registry.counter("kbi.etl.warehouse.queries-stopped").increment((double) queries);
  }
}
