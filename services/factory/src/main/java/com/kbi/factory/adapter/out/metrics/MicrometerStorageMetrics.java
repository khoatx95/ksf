package com.kbi.factory.adapter.out.metrics;

import com.kbi.factory.application.port.out.StorageMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** The business counters of PRD-002, {@code kbi.factory.*} (DEC-013 K26 Q3). */
public final class MicrometerStorageMetrics implements StorageMetrics {

  private final Counter versions;
  private final Counter bytes;

  /** Registers the counters. */
  public MicrometerStorageMetrics(MeterRegistry registry) {
    this.versions = registry.counter("kbi.factory.specs.versions");
    this.bytes = registry.counter("kbi.factory.artifacts.bytes");
  }

  @Override
  public void inputVersionStored() {
    versions.increment();
  }

  @Override
  public void artifactStored(long size) {
    bytes.increment((double) size);
  }
}
