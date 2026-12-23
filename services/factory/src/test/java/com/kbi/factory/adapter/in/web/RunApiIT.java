package com.kbi.factory.adapter.in.web;

import static com.kbi.factory.support.Contract.violations;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.in.GetTaskUseCase;
import com.kbi.factory.application.port.in.RunDueJobsUseCase;
import com.kbi.factory.application.port.in.SubmitRunWorkUseCase;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.support.Agent;
import com.kbi.factory.support.ApiTest;
import com.kbi.factory.support.Concurrently;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** The run API: starting, reading, approving and stopping runs (PRD-003). */
class RunApiIT extends ApiTest {

  @Autowired private GetTaskUseCase tasks;
  @Autowired private SubmitRunWorkUseCase submit;
  @Autowired private RunDueJobsUseCase jobs;

  private final String admin = unique("admin");
  private final String developer = unique("dev");

  private ResultActions start(String subject, String project, int inputVersion) throws Exception {
    return perform(
        post("/v1/projects/{id}/runs", project)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"inputVersion\":" + inputVersion + "}"),
        issuer.token(subject));
  }

  private String startRun(String project) throws Exception {
    MvcResult result = start(developer, project, 1).andExpect(status().isCreated()).andReturn();
    return body(result).get("id").asString();
  }

  private ResultActions act(String subject, String project, String run, String action)
      throws Exception {
    return perform(
        post("/v1/projects/{id}/runs/{run}/" + action, project, run), issuer.token(subject));
  }

  private String project() throws Exception {
    String project = projectWithTeam(admin, developer);
    submitInput(developer, project);
    return project;
  }

  private void submitWork(String project, String run) {
    Caller caller = new Caller(developer);
    ProjectId projectId = new ProjectId(UUID.fromString(project));
    RunId runId = new RunId(UUID.fromString(run));
    new Agent(tasks, submit).work(caller, projectId, runId);
  }

  @Test
  @Tag("API-001")
  @Tag("API-007")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-003")
  @Tag("CONTRACT-004")
  void startsRunAndShowsItWithItsHistory() throws Exception {
    String project = project();

    MvcResult started =
        start(developer, project, 1)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.number").value(1))
            .andExpect(jsonPath("$.state").value("WAITING_FOR_AGENT"))
            .andExpect(jsonPath("$.startedBy").value(developer))
            .andReturn();
    String run = body(started).get("id").asString();
    MvcResult read =
        perform(get("/v1/projects/{id}/runs/{run}", project, run), issuer.token(admin))
            .andExpect(status().isOk())
            .andReturn();
    MvcResult history =
        perform(get("/v1/projects/{id}/runs/{run}/history", project, run), issuer.token(admin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].event").value("START"))
            .andExpect(jsonPath("$.items[0].from").value("CREATED"))
            .andReturn();

    assertThat(violations(started)).isEmpty();
    assertThat(violations(read)).isEmpty();
    assertThat(violations(history)).isEmpty();
    assertThat(started.getResponse().getHeader("Location"))
        .isEqualTo("/v1/projects/" + project + "/runs/" + run);
  }

  @Test
  @Tag("API-008")
  @Tag("DB-009")
  void listsRunsNewestFirstAndPagesTheHistory() throws Exception {
    String project = project();
    startRun(project);
    String second = startRun(project);

    MvcResult first =
        perform(get("/v1/projects/{id}/runs", project).param("limit", "1"), issuer.token(developer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].number").value(2))
            .andReturn();
    perform(
            get("/v1/projects/{id}/runs", project)
                .param("limit", "1")
                .param("cursor", body(first).get("nextCursor").asString()),
            issuer.token(developer))
        .andExpect(jsonPath("$.items[0].number").value(1))
        .andExpect(jsonPath("$.nextCursor").doesNotExist());

    submitWork(project, second);
    MvcResult entries =
        perform(
                get("/v1/projects/{id}/runs/{run}/history", project, second).param("limit", "2"),
                issuer.token(developer))
            .andExpect(jsonPath("$.items.length()").value(2))
            .andReturn();
    perform(
            get("/v1/projects/{id}/runs/{run}/history", project, second)
                .param("cursor", body(entries).get("nextCursor").asString()),
            issuer.token(developer))
        .andExpect(jsonPath("$.items[0].number").value(3))
        .andExpect(jsonPath("$.items[0].event").value("SUBMIT"))
        .andExpect(jsonPath("$.nextCursor").doesNotExist());
    assertThat(violations(first)).isEmpty();
  }

  @Test
  void approvesOnlyWhatWaitsForApproval() throws Exception {
    String project = project();
    String run = startRun(project);

    MvcResult early =
        act(developer, project, run, "approval")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("RUN_STATE_CONFLICT"))
            .andReturn();
    assertThat(violations(early)).isEmpty();

    submitWork(project, run);
    jobs.runDueJobs();
    act(developer, project, run, "approval")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("FACTORY_RUNNING"));
    jobs.runDueJobs();

    perform(get("/v1/projects/{id}/runs/{run}", project, run), issuer.token(developer))
        .andExpect(jsonPath("$.state").value("COMPLETED"));
    act(developer, project, run, "stop")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("RUN_STATE_CONFLICT"));
  }

  @Test
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-004")
  @Tag("AUTHZ-005")
  @Tag("TENANT-001")
  @Tag("TENANT-002")
  void givesEachRoleOnlyItsOwnOperations() throws Exception {
    String project = project();
    String run = startRun(project);

    start(admin, project, 1).andExpect(status().isForbidden());
    act(admin, project, run, "approval").andExpect(status().isForbidden());

    String outsider = unique("outsider");
    String other = createProject(outsider);
    start(outsider, project, 1).andExpect(status().isNotFound());
    act(outsider, project, run, "stop").andExpect(status().isNotFound());
    perform(get("/v1/projects/{id}/runs", project), issuer.token(outsider))
        .andExpect(status().isNotFound());
    // A run of another project is not found through one's own.
    perform(get("/v1/projects/{id}/runs/{run}", other, run), issuer.token(outsider))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("RUN_NOT_FOUND"));
    perform(get("/v1/projects/{id}/runs/{run}/history", other, run), issuer.token(outsider))
        .andExpect(status().isNotFound());

    act(admin, project, run, "stop")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("STOPPED"));
  }

  @Test
  @Tag("API-002")
  @Tag("API-003")
  @Tag("ERR-001")
  @Tag("ERR-002")
  @Tag("CONTRACT-007")
  void answersInvalidRequestsWithProblems() throws Exception {
    String project = project();

    MvcResult unknownVersion =
        start(developer, project, 2)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("INPUT_NOT_FOUND"))
            .andReturn();
    start(developer, project, 0).andExpect(status().isBadRequest());
    perform(
            post("/v1/projects/{id}/runs", project)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"inputVersion\":1,\"state\":\"COMPLETED\"}"),
            issuer.token(developer))
        .andExpect(status().isBadRequest());
    perform(
            get("/v1/projects/{id}/runs", project).param("cursor", "bm90LWEtbnVtYmVy"),
            issuer.token(developer))
        .andExpect(status().isBadRequest());
    perform(
            get("/v1/projects/{id}/runs/{run}", project, UUID.randomUUID()),
            issuer.token(developer))
        .andExpect(status().isNotFound());
    assertThat(violations(unknownVersion)).isEmpty();
  }

  @Test
  @Tag("CON-002")
  @Tag("CON-007")
  void refusesSixthUnfinishedRunEvenWhenStartsRace() throws Exception {
    String project = project();
    List<String> started = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      started.add(startRun(project));
    }

    List<Callable<Integer>> racing = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      racing.add(() -> start(developer, project, 1).andReturn().getResponse().getStatus());
    }
    assertThat(Concurrently.run(racing)).containsExactlyInAnyOrder(201, 409, 409, 409);

    MvcResult refused =
        start(developer, project, 1)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ACTIVE_RUN_LIMIT"))
            .andReturn();
    assertThat(violations(refused)).isEmpty();
    // A finished run frees its place.
    act(developer, project, started.get(0), "stop").andExpect(status().isOk());
    start(developer, project, 1).andExpect(status().isCreated());
    assertThat(
            database.count(
                "select count(*) from pipeline_run where project_id = ?::uuid and run_state"
                    + " not in ('COMPLETED', 'STOPPED')",
                project))
        .isEqualTo(5);
  }
}
