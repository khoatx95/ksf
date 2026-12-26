package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.model.result.QualityCondition;
import com.kbi.etl.application.model.result.QualityFinding;
import com.kbi.etl.application.port.out.QualityMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Tags;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** The gauges {@code kbi.etl.quality.*} that the alerts read (PRD-023 FR-003). */
public final class MicrometerQualityMetrics implements QualityMetrics {

  private final Map<QualityCondition, MultiGauge> gauges = new EnumMap<>(QualityCondition.class);

  /** Shows the state in the registry. */
  public MicrometerQualityMetrics(MeterRegistry registry) {
    for (QualityCondition condition : QualityCondition.values()) {
      gauges.put(
          condition,
          MultiGauge.builder(
                  "kbi.etl.quality." + condition.name().toLowerCase(Locale.ROOT).replace('_', '-'))
              .register(registry));
    }
  }

  @Override
  public void show(QualityCondition condition, List<QualityFinding> findings) {
    Objects.requireNonNull(gauges.get(condition))
        .register(
            findings.stream()
                .<MultiGauge.Row<?>>map(
                    finding -> MultiGauge.Row.of(tags(finding), (double) finding.value()))
                .toList(),
            true);
  }

  private static Tags tags(QualityFinding finding) {
    List<Tag> tags = new ArrayList<>();
    tags.add(Tag.of("dataset.name", finding.dataset()));
    tags.add(Tag.of("owner.name", finding.owner()));
    finding.labels().forEach((name, value) -> tags.add(Tag.of(name, value)));
    return Tags.of(tags);
  }
}
