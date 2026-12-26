package com.kbi.etl.bootstrap;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.support.Infrastructure;
import com.kbi.etl.support.TokenIssuer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** With the flags at their default, off, no module exists. */
@SpringBootTest
@AutoConfigureMockMvc
class FeatureFlagIT {

  @Autowired private MockMvc mvc;

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    Infrastructure.register(registry);
  }

  private void absent(String... paths) throws Exception {
    String token = TokenIssuer.shared().token("admin", "administrator");
    for (String path : paths) {
      mvc.perform(
              org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path)
                  .header("Authorization", "Bearer " + token))
          .andExpect(status().isNotFound());
      mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path))
          .andExpect(status().isUnauthorized());
    }
  }

  @Test
  @Tag("CFG-006")
  @Tag("CFG-007")
  void hasNoModuleButKeepsSecurityAndHealth() throws Exception {
    absent("/v1/sources", "/v1/audit-events", "/v1/jobs", "/v1/runs/1");
    mvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                "/actuator/health"))
        .andExpect(status().isOk());
  }
}
