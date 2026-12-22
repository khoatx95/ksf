package com.kbi.factory.bootstrap;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.support.Database;
import com.kbi.factory.support.ObjectStorage;
import com.kbi.factory.support.TokenIssuer;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Readiness follows the database; liveness does not. Uses a database of its own, and stops it. */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext
class HealthIT {

  private static final Database OWN = Database.fresh();

  @Autowired private MockMvc mvc;

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    OWN.register(registry);
    TokenIssuer.shared().register(registry);
    ObjectStorage.shared().register(registry);
    registry.add("spring.datasource.hikari.connection-timeout", () -> "1000");
  }

  @AfterAll
  static void stop() {
    OWN.stop();
  }

  @Test
  @Tag("OBS-008")
  void isNotReadyWithoutItsDatabase() throws Exception {
    mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());

    OWN.stop();

    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() ->
            mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isServiceUnavailable()));
    mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
  }
}
