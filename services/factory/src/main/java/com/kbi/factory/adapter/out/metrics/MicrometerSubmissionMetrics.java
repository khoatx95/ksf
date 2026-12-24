package com.kbi.factory.adapter.out.metrics;

import com.kbi.factory.application.port.out.SubmissionMetrics;
import com.kbi.factory.domain.model.SubmissionKind;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Locale;

/**
 * The business counters of PRD-005, {@code kbi.factory.submissions.*} (DEC-013 K26 Q3), and of
 * PRD-008, {@code kbi.factory.code.*}.
 */
public final class MicrometerSubmissionMetrics implements SubmissionMetrics {

  private final MeterRegistry registry;

  /** Counts in the registry. */
  public MicrometerSubmissionMetrics(MeterRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void accepted(SubmissionKind kind) {
    if (kind == SubmissionKind.CODE) {
      registry.counter("kbi.factory.code.submissions").increment();
    } else {
      count("kbi.factory.submissions.accepted", kind);
    }
  }

  @Override
  public void rejected(SubmissionKind kind) {
    if (kind == SubmissionKind.CODE) {
      registry.counter("kbi.factory.code.refused").increment();
    } else {
      count("kbi.factory.submissions.rejected", kind);
    }
  }

  private void count(String name, SubmissionKind kind) {
    registry.counter(name, "kind", kind.name().toLowerCase(Locale.ROOT)).increment();
  }
}
