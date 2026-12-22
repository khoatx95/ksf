package com.kbi.factory.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.support.ApiTest;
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
    getProject(issuer.token(unique("reader")), "00000000-0000-0000-0000-000000000000")
        .andExpect(status().isNotFound());

    assertThat(
            registry
                .find("http.server.requests")
                .tag("uri", "/v1/projects/{projectId}")
                .tag("status", "404")
                .timer())
        .isNotNull();
  }

  @Test
  @Tag("OBS-003")
  void countsCreatedProjectsAndRefusedAccess() throws Exception {
    double created = counter("kbi.factory.projects.created");
    double denied = counter("kbi.factory.access.denied");

    String id = createProject(unique("admin"));
    getProject(issuer.token(unique("stranger")), id).andExpect(status().isNotFound());

    assertThat(counter("kbi.factory.projects.created")).isEqualTo(created + 1);
    assertThat(counter("kbi.factory.access.denied")).isEqualTo(denied + 1);
  }
}
