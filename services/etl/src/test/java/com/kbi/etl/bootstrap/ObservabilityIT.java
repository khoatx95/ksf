package com.kbi.etl.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.support.ApiTest;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Request and business metrics (DEC-013 K26 Q3). */
class ObservabilityIT extends ApiTest {

  @Autowired private MeterRegistry registry;

  private double counter(String name) {
    return registry.counter(name).count();
  }

  @Test
  @Tag("OBS-001")
  @Tag("OBS-002")
  void timesRequestsByRouteAndStatus() throws Exception {
    getPath(reader(), "/v1/sources/none").andExpect(status().isNotFound());
    assertThat(
            registry
                .find("http.server.requests")
                .tag("uri", "/v1/sources/{name}")
                .tag("status", "404")
                .timer())
        .isNotNull();
  }

  @Test
  @Tag("OBS-003")
  void countsRegisteredAndDisabledSources() throws Exception {
    double registered = counter("kbi.etl.sources.registered");
    double disabled = counter("kbi.etl.sources.disabled");
    String name = registered("orders");
    change(admin(), name, 1, definition("enabled", "false")).andExpect(status().isOk());
    assertThat(counter("kbi.etl.sources.registered")).isEqualTo(registered + 1);
    assertThat(counter("kbi.etl.sources.disabled")).isEqualTo(disabled + 1);
  }
}
