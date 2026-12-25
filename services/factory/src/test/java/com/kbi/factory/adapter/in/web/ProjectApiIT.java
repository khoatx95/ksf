package com.kbi.factory.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.support.ApiTest;
import com.kbi.factory.support.Contract;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/** The project API: responses, errors, input validation and the contract (PRD-001). */
class ProjectApiIT extends ApiTest {

  @Test
  @Tag("API-001")
  @Tag("API-007")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-003")
  @Tag("CONTRACT-004")
  void createsAndReadsProjectAsContracted() throws Exception {
    String admin = unique("admin");
    String name = unique("Billing");
    MvcResult created =
        postProject(
                issuer.token(admin), "{\"name\":\"" + name + "\",\"requiresSecondApprover\":true}")
            .andExpect(status().isCreated())
            .andExpect(header().exists("Location"))
            .andExpect(jsonPath("$.name").value(name))
            .andExpect(jsonPath("$.requiresSecondApprover").value(true))
            .andExpect(jsonPath("$.version").value(0))
            .andExpect(jsonPath("$.members[0].subject").value(admin))
            .andExpect(jsonPath("$.members[0].roles[0]").value("ADMINISTRATOR"))
            .andReturn();
    assertThat(Contract.violations(created)).isEmpty();

    MvcResult read =
        getProject(issuer.token(admin), body(created).get("id").asString())
            .andExpect(status().isOk())
            .andReturn();
    assertThat(Contract.violations(read)).isEmpty();
    assertThat(body(read)).isEqualTo(body(created));
  }

  @Test
  @Tag("CONTRACT-006")
  void keepsTheFieldsConsumersRead() throws Exception {
    String admin = unique("admin");
    String id = createProject(admin);
    JsonNode project = body(getProject(issuer.token(admin), id).andReturn());
    assertThat(project.propertyNames())
        .contains("id", "name", "requiresSecondApprover", "version", "members");
    assertThat(project.get("members").get(0).propertyNames()).contains("subject", "roles");

    JsonNode page = body(perform(get("/v1/projects"), issuer.token(admin)).andReturn());
    assertThat(page.get("items").get(0).propertyNames())
        .contains("id", "name", "requiresSecondApprover");

    JsonNode problem = body(getProject(issuer.token(unique("other")), id).andReturn());
    assertThat(problem.propertyNames()).contains("status", "code", "title", "detail");
  }

  @Test
  @Tag("API-008")
  void pagesThroughOwnProjectsInNameOrder() throws Exception {
    String admin = unique("admin");
    String token = issuer.token(admin);
    for (String suffix : List.of("c", "a", "b")) {
      postProject(token, "{\"name\":\"" + admin + "-" + suffix + "\"}")
          .andExpect(status().isCreated());
    }

    MvcResult first =
        perform(get("/v1/projects").param("limit", "2"), token)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.items[0].name").value(admin + "-a"))
            .andExpect(jsonPath("$.items[1].name").value(admin + "-b"))
            .andReturn();
    assertThat(Contract.violations(first)).isEmpty();

    perform(
            get("/v1/projects")
                .param("limit", "2")
                .param("cursor", body(first).get("nextCursor").asString()),
            token)
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].name").value(admin + "-c"))
        .andExpect(jsonPath("$.nextCursor").doesNotExist());
  }

  @Test
  @Tag("ABUSE-03")
  @Tag("INPUT-04")
  void refusesPageSizesOutsideTheRange() throws Exception {
    String token = issuer.token(unique("reader"));
    for (String limit : List.of("0", "101", "-1", "many")) {
      perform(get("/v1/projects").param("limit", limit), token).andExpect(status().isBadRequest());
    }
    perform(get("/v1/projects").param("cursor", "!!!"), token).andExpect(status().isBadRequest());
  }

  @Test
  @Tag("API-002")
  @Tag("ERR-002")
  @Tag("INPUT-01")
  @Tag("INPUT-03")
  @Tag("CONTRACT-007")
  void refusesInvalidRequestsWithProblemDetails() throws Exception {
    String token = issuer.token(unique("admin"));
    for (String invalid :
        List.of(
            "{}",
            "{\"name\":\"\"}",
            "{\"name\":\" leading space\"}",
            "{\"name\":\"" + "x".repeat(101) + "\"}",
            "{\"name\":\"a\\u0000b\"}")) {
      MvcResult result =
          postProject(token, invalid)
              .andExpect(status().isBadRequest())
              .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
              .andExpect(jsonPath("$.status").value(400))
              .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
              .andReturn();
      assertThat(Contract.responseViolations(result)).isEmpty();
    }
  }

  @Test
  @Tag("INPUT-12")
  void refusesMalformedJson() throws Exception {
    postProject(issuer.token(unique("admin")), "{\"name\":")
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
  }

  @Test
  @Tag("INPUT-02")
  void refusesOversizedBodies() throws Exception {
    String oversized = "{\"name\":\"" + "x".repeat(70_000) + "\"}";
    postProject(issuer.token(unique("admin")), oversized)
        .andExpect(status().isContentTooLarge())
        .andExpect(jsonPath("$.code").value("REQUEST_TOO_LARGE"));
  }

  @Test
  @Tag("INPUT-05")
  void refusesAssignmentOfProtectedFields() throws Exception {
    String admin = unique("admin");
    String name = unique("assigned");
    for (String field :
        List.of("\"id\":\"" + UUID.randomUUID() + "\"", "\"version\":7", "\"members\":[]")) {
      postProject(issuer.token(admin), "{\"name\":\"" + name + "\"," + field + "}")
          .andExpect(status().isBadRequest());
    }
    assertThat(database.count("select count(*) from project where project_name = ?", name))
        .isZero();
  }

  @Test
  @Tag("INPUT-06")
  void treatsSqlInInputAsData() throws Exception {
    String subject = "x' or '1'='1";
    String admin = unique("admin");
    String id = createProject(admin);

    putMembers(issuer.token(admin), id, members(0, admin, subject)).andExpect(status().isOk());
    perform(get("/v1/projects"), issuer.token(subject))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(id));
    assertThat(
            database.count("select count(*) from project_member where member_subject = ?", subject))
        .isEqualTo(1);
    postProject(issuer.token(admin), "{\"name\":\"a'; drop table project;--\"}")
        .andExpect(status().isBadRequest());
  }

  /** The database cannot store NUL, so it is the request that is wrong. */
  @Test
  void refusesSubjectWithTheNulCharacter() throws Exception {
    String admin = unique("admin");
    String id = createProject(admin);

    putMembers(issuer.token(admin), id, members(0, admin, "a\\u0000b"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_MEMBERSHIP"));
  }

  @Test
  @Tag("API-003")
  @Tag("ERR-001")
  void answersNotFoundForMissingProject() throws Exception {
    MvcResult result =
        getProject(issuer.token(unique("reader")), UUID.randomUUID().toString())
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("PROJECT_NOT_FOUND"))
            .andReturn();
    assertThat(Contract.violations(result)).isEmpty();
  }

  @Test
  @Tag("API-004")
  @Tag("ERR-006")
  void answersConflictForTakenName() throws Exception {
    String token = issuer.token(unique("admin"));
    String body = "{\"name\":\"" + unique("taken") + "\"}";
    postProject(token, body).andExpect(status().isCreated());

    MvcResult second =
        postProject(token, body)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("PROJECT_NAME_TAKEN"))
            .andExpect(jsonPath("$.detail").value("Project name already in use"))
            .andReturn();
    assertThat(Contract.violations(second)).isEmpty();
  }

  @Test
  @Tag("API-005")
  void refusesUnsupportedMethods() throws Exception {
    perform(delete("/v1/projects"), issuer.token(unique("admin")))
        .andExpect(status().isMethodNotAllowed());
  }

  @Test
  @Tag("API-006")
  void refusesUnsupportedMediaTypes() throws Exception {
    perform(
            post("/v1/projects").contentType(MediaType.TEXT_PLAIN).content("name"),
            issuer.token(unique("admin")))
        .andExpect(status().isUnsupportedMediaType());
  }

  @Test
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-005")
  @Tag("CONFIG-05")
  @Tag("OBS-002")
  void answersUnexpectedFailuresWithoutInternals() throws Exception {
    String token = issuer.token(unique("reader"));
    database.execute("revoke select on project from factory_app");
    try {
      MvcResult result =
          perform(get("/v1/projects"), token)
              .andExpect(status().isInternalServerError())
              .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
              .andExpect(jsonPath("$.detail").value("The request could not be completed"))
              .andReturn();
      assertThat(result.getResponse().getContentAsString())
          .doesNotContain("Exception", "select", "project_member", "factory_app", "\\tat ");
      assertThat(Contract.violations(result)).isEmpty();
    } finally {
      database.execute("grant select on project to factory_app");
    }
  }
}
