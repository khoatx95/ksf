package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.port.out.ShareMetrics;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicInteger;

/** Shows how many shares there are. */
public final class MicrometerShareMetrics implements ShareMetrics {

  private final AtomicInteger active;
  private final AtomicInteger revoked;
  private final AtomicInteger failed;

  /** Counts in the registry. */
  public MicrometerShareMetrics(MeterRegistry registry) {
    this.active = gauge(registry, "active");
    this.revoked = gauge(registry, "revoked");
    this.failed = gauge(registry, "failed");
  }

  private static AtomicInteger gauge(MeterRegistry registry, String name) {
    AtomicInteger value = new AtomicInteger();
    Gauge.builder("kbi.etl.shares." + name, value, AtomicInteger::get).register(registry);
    return value;
  }

  @Override
  public void shares(int active, int revoked, int failed) {
    this.active.set(active);
    this.revoked.set(revoked);
    this.failed.set(failed);
  }
}
