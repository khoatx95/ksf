package com.kbi.factory.adapter.out.metrics;

import com.kbi.factory.application.port.out.DecisionMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** The decision counters of PRD-006, {@code kbi.factory.approvals.*}. */
public final class MicrometerDecisionMetrics implements DecisionMetrics {

  private final Counter granted;
  private final Counter rejected;
  private final Counter cleared;

  /** Registers the counters. */
  public MicrometerDecisionMetrics(MeterRegistry registry) {
    this.granted = registry.counter("kbi.factory.approvals.granted");
    this.rejected = registry.counter("kbi.factory.approvals.rejected");
    this.cleared = registry.counter("kbi.factory.alarms.cleared");
  }

  @Override
  public void approvalGranted() {
    granted.increment();
  }

  @Override
  public void rejected() {
    rejected.increment();
  }

  @Override
  public void alarmCleared() {
    cleared.increment();
  }
}
