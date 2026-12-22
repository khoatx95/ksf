package com.kbi.factory.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.adapter.in.web.controller.ProjectController;
import com.kbi.factory.support.Database;
import com.kbi.factory.support.TokenIssuer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** With the flag at its default, off, the project API does not exist (PRD-001 rollout). */
@SpringBootTest
@AutoConfigureMockMvc
class FeatureFlagIT {

  @Autowired private MockMvc mvc;
  @Autowired private ApplicationContext context;

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    Database.shared().register(registry);
    TokenIssuer.shared().register(registry);
  }

  @Test
  @Tag("CFG-006")
  @Tag("CFG-007")
  void hasNoProjectApiButKeepsSecurityAndHealth() throws Exception {
    assertThat(context.getBeanNamesForType(ProjectController.class)).isEmpty();
    String token = TokenIssuer.shared().token("admin");
    mvc.perform(get("/v1/projects").header("Authorization", "Bearer " + token))
        .andExpect(status().isNotFound());
    mvc.perform(
            post("/v1/projects")
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content("{\"name\":\"off\"}"))
        .andExpect(status().isNotFound());
    mvc.perform(get("/v1/projects")).andExpect(status().isUnauthorized());
    mvc.perform(get("/actuator/health")).andExpect(status().isOk());
  }
}
