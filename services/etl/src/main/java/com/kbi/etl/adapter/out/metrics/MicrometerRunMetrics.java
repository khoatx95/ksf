package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.port.out.RunMetrics;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.Run;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

/** The business metrics of PRD-016, {@code kbi.etl.runs.*} (DEC-013 K26 Q3). */
public final class MicrometerRunMetrics implements RunMetrics {

  private final MeterRegistry registry;

  /** Counts in the registry. */
  public MicrometerRunMetrics(MeterRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void started(JobKind kind, Run run, Instant at) {
    registry.counter("kbi.etl.runs.started", tags(kind)).increment();
    Instant scheduled = run.scheduledFor();
    if (scheduled != null) {
      registry
          .timer("kbi.etl.runs.start.delay", tags(kind))
          .record(Duration.between(scheduled, at));
    }
  }

  @Override
  public void failed(JobKind kind) {
    registry.counter("kbi.etl.runs.failed", tags(kind)).increment();
  }

  private static Tags tags(JobKind kind) {
    return Tags.of("job.kind", kind.name().toLowerCase(Locale.ROOT));
  }
}
