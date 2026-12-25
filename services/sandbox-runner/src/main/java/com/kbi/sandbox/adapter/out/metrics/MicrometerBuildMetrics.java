package com.kbi.sandbox.adapter.out.metrics;

import com.kbi.sandbox.application.port.out.BuildMetrics;
import com.kbi.sandbox.domain.model.BuildOutcome;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Locale;

/** The duration of each build, by what came of it. */
public final class MicrometerBuildMetrics implements BuildMetrics {

  private final MeterRegistry registry;

  /** Registers one timer for each outcome, so that each is reported from the start. */
  public MicrometerBuildMetrics(MeterRegistry registry) {
    this.registry = registry;
    for (BuildOutcome outcome : BuildOutcome.values()) {
      timer(outcome);
    }
  }

  @Override
  public void built(BuildOutcome outcome, Duration took) {
    timer(outcome).record(took);
  }

  private Timer timer(BuildOutcome outcome) {
    return registry.timer("kbi.sandbox.builds", "outcome", outcome.name().toLowerCase(Locale.ROOT));
  }
}
