package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.port.out.ServingMetrics;
import com.kbi.etl.domain.model.DatasetName;
import io.micrometer.core.instrument.MeterRegistry;

/** Counts the requests to the data API; the clients are registered ones, so few. */
public final class MicrometerServingMetrics implements ServingMetrics {

  private final MeterRegistry registry;

  /** Counts in the registry. */
  public MicrometerServingMetrics(MeterRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void read(DatasetName dataset, String client) {
    registry
        .counter(
            "kbi.etl.data-api.requests", "dataset.name", dataset.value(), "client.name", client)
        .increment();
  }

  @Override
  public void refused(String reason) {
    registry.counter("kbi.etl.data-api.rejected", "reason", reason).increment();
  }
}
