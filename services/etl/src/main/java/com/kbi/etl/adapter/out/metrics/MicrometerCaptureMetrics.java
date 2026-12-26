package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.port.out.CaptureMetrics;
import com.kbi.etl.domain.model.SourceName;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.jspecify.annotations.Nullable;

/** The metrics {@code kbi.etl.cdc.*} of PRD-020 that describe a source and not an event. */
public final class MicrometerCaptureMetrics implements CaptureMetrics {

  private static final String SOURCE = "source.name";

  private final MeterRegistry registry;
  private final Map<String, AtomicLong> values = new ConcurrentHashMap<>();

  /** Reports to the registry. */
  public MicrometerCaptureMetrics(MeterRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void down(SourceName source, boolean isDown) {
    value("kbi.etl.cdc.down", null, source).set(isDown ? 1 : 0);
  }

  @Override
  public void retained(SourceName source, long bytes) {
    value("kbi.etl.cdc.slot-retained", "bytes", source).set(bytes);
  }

  private AtomicLong value(String name, @Nullable String unit, SourceName source) {
    return values.computeIfAbsent(
        name + "/" + source.value(),
        key -> {
          AtomicLong value = new AtomicLong();
          Gauge.builder(name, value, AtomicLong::doubleValue)
              .baseUnit(unit)
              .tag(SOURCE, source.value())
              .register(registry);
          return value;
        });
  }
}
