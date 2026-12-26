package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.port.out.DeletionMetrics;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** The metrics of the deletion, {@code kbi.etl.quality.*} (PRD-023). */
public final class MicrometerDeletionMetrics implements DeletionMetrics {

  private static final String COMPLETED = "kbi.etl.quality.erasures-completed";
  private static final String STORE = "store.name";

  private final MeterRegistry registry;
  private final Map<String, AtomicInteger> failures = new ConcurrentHashMap<>();
  private final AtomicLong waiting = new AtomicLong();

  /** Reports to the registry; the counter begins at 0. */
  public MicrometerDeletionMetrics(MeterRegistry registry) {
    this.registry = registry;
    registry.counter(COMPLETED);
    Gauge.builder("kbi.etl.quality.erasure-age", waiting, AtomicLong::doubleValue)
        .baseUnit("seconds")
        .register(registry);
  }

  @Override
  public void expired(String store, long records, boolean isDeleted) {
    registry
        .counter(
            "kbi.etl.quality.records-expired",
            STORE,
            store,
            "outcome",
            isDeleted ? "deleted" : "reported")
        .increment((double) records);
  }

  @Override
  public void failed(String store, boolean isFailed) {
    failures
        .computeIfAbsent(
            store,
            name -> {
              AtomicInteger state = new AtomicInteger();
              Gauge.builder("kbi.etl.quality.deletion-failed", state, AtomicInteger::doubleValue)
                  .tag(STORE, name)
                  .register(registry);
              return state;
            })
        .set(isFailed ? 1 : 0);
  }

  @Override
  public void erased() {
    registry.counter(COMPLETED).increment();
  }

  @Override
  public void waiting(Duration age) {
    waiting.set(age.toSeconds());
  }
}
