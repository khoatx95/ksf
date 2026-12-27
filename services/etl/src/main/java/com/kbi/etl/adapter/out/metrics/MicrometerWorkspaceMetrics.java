package com.kbi.etl.adapter.out.metrics;

import com.kbi.etl.application.port.out.WorkspaceMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import java.util.Map;

/** Shows how full each workspace is. */
public final class MicrometerWorkspaceMetrics implements WorkspaceMetrics {

  private final MultiGauge used;

  /** Shows it in the registry. */
  public MicrometerWorkspaceMetrics(MeterRegistry registry) {
    this.used = MultiGauge.builder("kbi.etl.workspaces.used-ratio").register(registry);
  }

  @Override
  public void used(Map<String, Double> shares) {
    used.register(
        shares.entrySet().stream()
            .<MultiGauge.Row<?>>map(share ->
                MultiGauge.Row.of(Tags.of("workspace.name", share.getKey()), share.getValue()))
            .toList(),
        true);
  }
}
