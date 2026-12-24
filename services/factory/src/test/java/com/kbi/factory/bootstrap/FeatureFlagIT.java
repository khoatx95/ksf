package com.kbi.factory.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.adapter.in.scheduling.ArtifactPurgeScheduler;
import com.kbi.factory.adapter.in.scheduling.ClaimExpiryScheduler;
import com.kbi.factory.adapter.in.scheduling.JobScheduler;
import com.kbi.factory.adapter.in.web.controller.AgentController;
import com.kbi.factory.adapter.in.web.controller.DecisionController;
import com.kbi.factory.adapter.in.web.controller.InputController;
import com.kbi.factory.adapter.in.web.controller.PasskeyController;
import com.kbi.factory.adapter.in.web.controller.ProjectController;
import com.kbi.factory.adapter.in.web.controller.RunController;
import com.kbi.factory.support.Database;
import com.kbi.factory.support.ObjectStorage;
import com.kbi.factory.support.TokenIssuer;
import java.util.UUID;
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
    ObjectStorage.shared().register(registry);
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

  @Test
  @Tag("CFG-007")
  void hasNoInputApiButStillPurgesExpiredContent() throws Exception {
    assertThat(context.getBeanNamesForType(InputController.class)).isEmpty();
    String token = TokenIssuer.shared().token("admin");
    mvc.perform(
            get("/v1/projects/{id}/inputs", UUID.randomUUID())
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isNotFound());
    // Retention applies to what is stored, whether or not the feature is on.
    assertThat(context.getBeanNamesForType(ArtifactPurgeScheduler.class)).hasSize(1);
  }

  @Test
  @Tag("CFG-007")
  void hasNoRunApiAndNoWorker() throws Exception {
    assertThat(context.getBeanNamesForType(RunController.class)).isEmpty();
    assertThat(context.getBeanNamesForType(JobScheduler.class)).isEmpty();
    String token = TokenIssuer.shared().token("admin");
    mvc.perform(
            get("/v1/projects/{id}/runs", UUID.randomUUID())
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isNotFound());
  }

  @Test
  @Tag("CFG-007")
  void hasNoMcpServerAndNoAgentEndpoints() throws Exception {
    assertThat(context.getBeanNamesForType(AgentController.class)).isEmpty();
    assertThat(context.getBeanNamesForType(ClaimExpiryScheduler.class)).isEmpty();
    String token = TokenIssuer.shared().token("admin");
    UUID id = UUID.randomUUID();
    mvc.perform(
            post("/mcp/projects/{id}", id)
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isNotFound());
    mvc.perform(
            put("/v1/projects/{id}/agent-access", id).header("Authorization", "Bearer " + token))
        .andExpect(status().isNotFound());
    mvc.perform(
            delete("/v1/projects/{id}/runs/{run}/claim", id, id)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isNotFound());
  }

  @Test
  @Tag("CFG-007")
  void hasNoConsoleNoPasskeysAndNoApproval() throws Exception {
    assertThat(context.getBeanNamesForType(DecisionController.class)).isEmpty();
    assertThat(context.getBeanNamesForType(PasskeyController.class)).isEmpty();
    String token = TokenIssuer.shared().token("admin");
    UUID id = UUID.randomUUID();
    mvc.perform(get("/console/config.json")).andExpect(status().isNotFound());
    mvc.perform(get("/console/index.html")).andExpect(status().isNotFound());
    mvc.perform(get("/v1/passkeys").header("Authorization", "Bearer " + token))
        .andExpect(status().isNotFound());
    mvc.perform(
            post("/v1/projects/{id}/runs/{run}/approval", id, id)
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isNotFound());
  }
}
