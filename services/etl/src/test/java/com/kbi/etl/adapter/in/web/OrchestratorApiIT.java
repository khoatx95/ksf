package com.kbi.etl.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.support.ApiTest;
import com.kbi.etl.support.Contract;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** Jobs and runs through the API, worked on by the application's own workers (PRD-016). */
class OrchestratorApiIT extends ApiTest {

  private static String job(int version, String more) {
    return "{\"version\":" + version + ",\"kind\":\"PROBE\",\"enabled\":true" + more + "}";
  }

  private String saved(String prefix, String more) throws Exception {
    String name = unique(prefix);
    MvcResult result =
        putJson(admin(), "/v1/jobs/" + name, job(0, more)).andExpect(status().isOk()).andReturn();
    assertThat(Contract.violations(result)).isEmpty();
    return name;
  }

  private String started(String name) throws Exception {
    MvcResult result =
        postJson(operator(), "/v1/jobs/" + name + "/runs", "{}")
            .andExpect(status().isCreated())
            .andReturn();
    assertThat(Contract.violations(result)).isEmpty();
    String id = body(result).get("id").asString();
    assertThat(result.getResponse().getHeader("Location")).isEqualTo("/v1/runs/" + id);
    return id;
  }

  private void awaitState(String run, String state) {
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() ->
            getPath(reader(), "/v1/runs/" + run).andExpect(jsonPath("$.run.state").value(state)));
  }

  @Test
  void runsJobToItsEnd() throws Exception {
    String name = saved("probe", ",\"options\":{\"steps\":\"3\"}");
    String run = started(name);
    awaitState(run, "COMPLETED");

    MvcResult details =
        getPath(reader(), "/v1/runs/" + run)
            .andExpect(jsonPath("$.run.committedSteps").value(3))
            .andExpect(jsonPath("$.history[1].event").value("COMPLETE"))
            .andReturn();
    assertThat(Contract.violations(details)).isEmpty();
    MvcResult cursor =
        getPath(reader(), "/v1/jobs/" + name + "/cursor")
            .andExpect(jsonPath("$.position").value(run))
            .andReturn();
    assertThat(Contract.violations(cursor)).isEmpty();
    postJson(operator(), "/v1/runs/" + run + "/stop", "")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
  }

  @Test
  void failsAndIsGivenUp() throws Exception {
    String name = saved("failing", ",\"options\":{\"failAtStep\":\"1\"}");
    String run = started(name);
    awaitState(run, "FAILED");
    MvcResult abandoned =
        postJson(operator(), "/v1/runs/" + run + "/abandon", "")
            .andExpect(jsonPath("$.state").value("STOPPED"))
            .andExpect(jsonPath("$.failure").value("The probe fails at step 1"))
            .andReturn();
    assertThat(Contract.violations(abandoned)).isEmpty();
  }

  @Test
  @Tag("TX-008")
  void oneLiveRunPerJob() throws Exception {
    String name = saved("slow", ",\"options\":{\"stepMillis\":\"60000\"}");
    String run = started(name);
    MvcResult second =
        postJson(operator(), "/v1/jobs/" + name + "/runs", "{}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("RUN_LIVE"))
            .andReturn();
    assertThat(Contract.violations(second)).isEmpty();
    putJson(operator(), "/v1/jobs/" + name + "/cursor", "{}").andExpect(status().isConflict());
    // A stop at the moment when a worker takes the run is a concurrent change, which the API
    // refuses.
    awaitState(run, "RUNNING");
    postJson(operator(), "/v1/runs/" + run + "/stop", "").andExpect(status().isOk());
    awaitState(run, "STOPPED");
    postJson(operator(), "/v1/runs/" + run + "/restart", "").andExpect(status().isConflict());
  }

  @Test
  void backfillsDays() throws Exception {
    String name = saved("days", "");
    MvcResult run =
        postJson(
                operator(),
                "/v1/jobs/" + name + "/runs",
                "{\"backfill\":{\"from\":\"2026-11-01\",\"to\":\"2026-11-30\"}}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.trigger").value("BACKFILL"))
            .andExpect(jsonPath("$.to").value("2026-11-30"))
            .andReturn();
    assertThat(Contract.violations(run)).isEmpty();
    awaitState(body(run).get("id").asString(), "COMPLETED");
    getPath(reader(), "/v1/jobs/" + name + "/cursor").andExpect(status().isNotFound());
    postJson(
            operator(),
            "/v1/jobs/" + name + "/runs",
            "{\"backfill\":{\"from\":\"2026-11-30\",\"to\":\"2026-11-01\"}}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_RANGE"));
  }

  @Test
  void refusesJobsThatBreakRules() throws Exception {
    String first = saved("first", "");
    String second = saved("second", ",\"dependsOn\":[\"" + first + "\"]");
    for (String refused :
        List.of(
            job(1, ",\"dependsOn\":[\"" + second + "\"]"),
            job(1, ",\"dependsOn\":[\"no-such-job\"]"),
            job(1, ",\"schedule\":\"hourly\""))) {
      MvcResult result =
          putJson(admin(), "/v1/jobs/" + first, refused)
              .andExpect(status().isBadRequest())
              .andExpect(jsonPath("$.code").value("INVALID_JOB"))
              .andReturn();
      assertThat(Contract.responseViolations(result)).isEmpty();
    }
    putJson(admin(), "/v1/jobs/" + first, job(0, ""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CONCURRENT_CHANGE"));
    putJson(admin(), "/v1/jobs/" + first, job(1, ",\"schedule\":\"0 1 * * *\""))
        .andExpect(jsonPath("$.version").value(2));
    putJson(admin(), "/v1/jobs/extract-orders", job(0, "")).andExpect(status().isBadRequest());
  }

  @Test
  void listsJobsAndRuns() throws Exception {
    String source = registered("listed");
    MvcResult job =
        getPath(reader(), "/v1/jobs/extract-" + source)
            .andExpect(jsonPath("$.kind").value("EXTRACT"))
            .andExpect(jsonPath("$.schedule").value("0 * * * *"))
            .andReturn();
    assertThat(Contract.violations(job)).isEmpty();
    MvcResult jobs = getPath(reader(), "/v1/jobs?limit=1").andReturn();
    assertThat(Contract.violations(jobs)).isEmpty();
    assertThat(body(jobs).get("items")).hasSize(1);

    String name = saved("listed", "");
    String first = started(name);
    awaitState(first, "COMPLETED");
    String second = started(name);
    awaitState(second, "COMPLETED");
    MvcResult page = getPath(reader(), "/v1/jobs/" + name + "/runs?limit=1").andReturn();
    assertThat(Contract.violations(page)).isEmpty();
    assertThat(body(page).at("/items/0/id").asString()).isEqualTo(second);
    getPath(
            reader(),
            "/v1/jobs/" + name + "/runs?limit=1&cursor=" + body(page).get("nextCursor").asString())
        .andExpect(jsonPath("$.items[0].id").value(first))
        .andExpect(jsonPath("$.nextCursor").doesNotExist());
    getPath(reader(), "/v1/jobs/none/runs").andExpect(status().isNotFound());
    getPath(reader(), "/v1/runs/" + UUID.randomUUID()).andExpect(status().isNotFound());
  }

  @Test
  void rolesDecideWhoChangesWhat() throws Exception {
    String name = saved("roles", "");
    putJson(operator(), "/v1/jobs/" + name, job(1, "")).andExpect(status().isForbidden());
    postJson(reader(), "/v1/jobs/" + name + "/runs", "{}").andExpect(status().isForbidden());
    putJson(reader(), "/v1/jobs/" + name + "/cursor", "{}").andExpect(status().isForbidden());
    postJson(reader(), "/v1/runs/" + UUID.randomUUID() + "/stop", "")
        .andExpect(status().isForbidden());
    MvcResult reset =
        putJson(operator(), "/v1/jobs/" + name + "/cursor", "{\"position\":\"page-9\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.position").value("page-9"))
            .andReturn();
    assertThat(Contract.violations(reset)).isEmpty();
  }
}
