package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.port.out.CaptureMetrics;
import com.kbi.etl.domain.model.Source;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.jspecify.annotations.Nullable;

/** The metrics {@code kbi.etl.cdc.*} of PRD-020 that describe a source and not an event. */
public final class MicrometerCaptureMetrics implements CaptureMetrics {

  private final MeterRegistry registry;
  private final Map<String, Shown> gauges = new ConcurrentHashMap<>();

  private record Shown(AtomicLong value, Tags tags, Gauge gauge) {}

  /** Reports to the registry. */
  public MicrometerCaptureMetrics(MeterRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void down(Source source, boolean isDown) {
    show("kbi.etl.cdc.down", null, source, isDown ? 1 : 0);
  }

  @Override
  public void retained(Source source, long bytes) {
    show("kbi.etl.cdc.slot-retained", "bytes", source, bytes);
  }

  private void show(String name, @Nullable String unit, Source source, long value) {
    Tags tags =
        Tags.of(
            "source.name",
            source.name().value(),
            "dataset.name",
            source.definition().dataset().value(),
            "owner.name",
            source.definition().owner());
    gauges
        .compute(
            name + "/" + source.name().value(),
            (key, shown) -> {
              if (shown != null && shown.tags().equals(tags)) {
                return shown;
              }
              if (shown != null) {
                // Another owner: the old one must not get alerts any more.
                registry.remove(shown.gauge());
              }
              AtomicLong holder = new AtomicLong();
              return new Shown(
                  holder,
                  tags,
                  Gauge.builder(name, holder, AtomicLong::doubleValue)
                      .baseUnit(unit)
                      .tags(tags)
                      .register(registry));
            })
        .value()
        .set(value);
  }
}
