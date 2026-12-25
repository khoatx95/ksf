package com.kbi.factory.adapter.out.metrics;

import com.kbi.factory.application.port.out.BuildMetrics;
import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.RuleStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Locale;

/** The build and review metrics of PRD-009 and PRD-010. */
public final class MicrometerBuildMetrics implements BuildMetrics {

  private final MeterRegistry registry;
  private final Counter outages;

  /** Registers the outage counter. */
  public MicrometerBuildMetrics(MeterRegistry registry) {
    this.registry = registry;
    this.outages = registry.counter("kbi.factory.builds.outages");
  }

  @Override
  public void built(BuildStatus status, Duration took) {
    Timer timer =
        registry.timer(
            "kbi.factory.builds.duration", "outcome", status.name().toLowerCase(Locale.ROOT));
    timer.record(took);
  }

  @Override
  public void reviewed(CodeReview review) {
    review.findings().forEach(finding -> counted(finding.kind().name(), finding.blocks()));
    review.rules().stream()
        .filter(rule -> rule.status() != RuleStatus.TESTED)
        .forEach(rule -> counted(rule.status().name(), true));
  }

  private void counted(String kind, boolean blocking) {
    registry
        .counter(
            "kbi.factory.reviews.findings",
            "kind",
            kind.toLowerCase(Locale.ROOT),
            "blocking",
            Boolean.toString(blocking))
        .increment();
  }

  @Override
  public void outage() {
    outages.increment();
  }
}
