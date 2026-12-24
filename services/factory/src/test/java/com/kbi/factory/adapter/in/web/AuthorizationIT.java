package com.kbi.factory.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.command.UpdateProjectSettingsCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.in.UpdateProjectSettingsUseCase;
import com.kbi.factory.domain.exception.OperationNotPermittedException;
import com.kbi.factory.domain.exception.ProjectNotFoundException;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.support.ApiTest;
import com.kbi.factory.support.Contract;
import com.kbi.factory.support.TokenIssuer;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Roles and isolation between projects (PRD-001 FR-002, FR-003, FR-004). */
@ExtendWith(OutputCaptureExtension.class)
class AuthorizationIT extends ApiTest {

  private static final String SETTINGS = "{\"version\":1,\"requiresSecondApprover\":true}";

  @Autowired private UpdateProjectSettingsUseCase updateSettings;
  @Autowired private RequestMappingHandlerMapping requestMappingHandlerMapping;

  @Test
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-07")
  void letsAnAdministratorChangeMembersAndSettings() throws Exception {
    String admin = unique("admin");
    String developer = unique("dev");
    String id = createProject(admin);

    putMembers(issuer.token(admin), id, members(0, admin, developer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.members.length()").value(2))
        .andExpect(jsonPath("$.version").value(1));
    patchProject(issuer.token(admin), id, SETTINGS)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.requiresSecondApprover").value(true));
    getProject(issuer.token(developer), id).andExpect(status().isOk());
  }

  @Test
  void letsAnySignedInPersonCreateProjectAndAdministerIt() throws Exception {
    String person = unique("person");

    postProject(issuer.token(person), "{\"name\":\"" + unique("project") + "\"}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.members.length()").value(1))
        .andExpect(jsonPath("$.members[0].subject").value(person))
        .andExpect(jsonPath("$.members[0].roles[0]").value("ADMINISTRATOR"));
  }

  @Test
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-01")
  @Tag("AUTHZ-02")
  @Tag("AUTHZ-04")
  @Tag("AUTHZ-005")
  @Tag("AUTHZ-06")
  void refusesOperationsOutsideTheCallersRoles() throws Exception {
    String admin = unique("admin");
    String developer = unique("dev");
    String id = createProject(admin);
    putMembers(issuer.token(admin), id, members(0, admin, developer)).andExpect(status().isOk());

    // A developer can neither change members, not even to promote themselves, nor settings.
    MvcResult refused =
        putMembers(issuer.token(developer), id, members(1, developer))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("OPERATION_NOT_PERMITTED"))
            .andReturn();
    assertThat(Contract.violations(refused)).isEmpty();
    patchProject(issuer.token(developer), id, SETTINGS).andExpect(status().isForbidden());
    // A role claimed in the token grants nothing inside a project.
    putMembers(
            issuer.sign(
                TokenIssuer.claims(developer)
                    .claim("roles", List.of("ADMINISTRATOR"))
                    .claim("realm_access", Map.of("roles", List.of("ADMINISTRATOR", "admin")))
                    .build()),
            id,
            members(1, developer))
        .andExpect(status().isForbidden());
    getProject(issuer.token(admin), id).andExpect(jsonPath("$.version").value(1));
  }

  @Test
  @Tag("AUTHZ-003")
  @Tag("AUTHZ-05")
  void enforcesRolesInTheUseCaseForEveryEntryPoint() throws Exception {
    String admin = unique("admin");
    String developer = unique("dev");
    String id = createProject(admin);
    putMembers(issuer.token(admin), id, members(0, admin, developer)).andExpect(status().isOk());
    var command = new UpdateProjectSettingsCommand(new ProjectId(UUID.fromString(id)), 1, true);

    assertThatThrownBy(() -> updateSettings.updateSettings(new Caller(developer), command))
        .isInstanceOf(OperationNotPermittedException.class);
    assertThatThrownBy(() -> updateSettings.updateSettings(new Caller(unique("x")), command))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  @Tag("TENANT-001")
  @Tag("TENANT-002")
  @Tag("TENANT-003")
  @Tag("TENANT-01")
  @Tag("TENANT-02")
  @Tag("TENANT-03")
  @Tag("TENANT-05")
  @Tag("AUTHZ-004")
  @Tag("AUTHZ-03")
  void answersForeignProjectExactlyAsMissingOne() throws Exception {
    String adminA = unique("admin-a");
    String adminB = unique("admin-b");
    createProject(adminA);
    String projectB = createProject(adminB);
    String missing = UUID.randomUUID().toString();
    String tokenA = issuer.token(adminA);

    for (var attempt : List.of(projectB, missing)) {
      getProject(tokenA, attempt).andExpect(status().isNotFound());
      patchProject(tokenA, attempt, "{\"version\":0,\"requiresSecondApprover\":true}")
          .andExpect(status().isNotFound());
      // Replacing B's members would delete B's memberships.
      putMembers(tokenA, attempt, members(0, adminA)).andExpect(status().isNotFound());
    }
    assertThat(comparable(getProject(tokenA, projectB).andReturn()))
        .isEqualTo(comparable(getProject(tokenA, missing).andReturn()));
    getProject(issuer.token(adminB), projectB)
        .andExpect(jsonPath("$.version").value(0))
        .andExpect(jsonPath("$.requiresSecondApprover").value(false))
        .andExpect(jsonPath("$.members.length()").value(1));
  }

  /** The problem without what differs per request: the path and the trace. */
  private Map<String, Object> comparable(MvcResult result) throws Exception {
    Map<String, Object> problem = new HashMap<>();
    body(result)
        .properties()
        .forEach(entry -> problem.put(entry.getKey(), entry.getValue().toString()));
    problem.remove("instance");
    problem.remove("traceId");
    problem.put("httpStatus", result.getResponse().getStatus());
    return problem;
  }

  @Test
  @Tag("TENANT-004")
  @Tag("TENANT-04")
  @Tag("TENANT-009")
  void listsOnlyTheCallersProjects() throws Exception {
    String adminA = unique("admin-a");
    String adminB = unique("admin-b");
    String projectA = createProject(adminA);
    String projectB = createProject(adminB);

    perform(get("/v1/projects").param("limit", "100"), issuer.token(adminA))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(projectA));
    perform(get("/v1/projects"), issuer.token(unique("nobody")))
        .andExpect(jsonPath("$.items.length()").value(0));
    // A cursor made from another project's name reveals nothing of it.
    String nameB =
        body(getProject(issuer.token(adminB), projectB).andReturn()).get("name").asString();
    String cursor =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(nameB.substring(0, 3).getBytes(StandardCharsets.UTF_8));
    perform(get("/v1/projects").param("cursor", cursor), issuer.token(unique("nobody")))
        .andExpect(jsonPath("$.items.length()").value(0));
  }

  @Test
  @Tag("TENANT-007")
  @Tag("TENANT-09")
  void refusesRequestThatNamesNoUsableProjectOrCaller() throws Exception {
    getProject(issuer.token(unique("p")), "not-a-project").andExpect(status().isBadRequest());
    mvc.perform(get("/v1/projects/{id}", UUID.randomUUID())).andExpect(status().isUnauthorized());
  }

  @Test
  @Tag("AUDIT-02")
  void recordsRefusedAccess(CapturedOutput output) throws Exception {
    String admin = unique("admin");
    String stranger = unique("stranger");
    String id = createProject(admin);
    getProject(issuer.token(stranger), id).andExpect(status().isNotFound());
    String developer = unique("dev");
    putMembers(issuer.token(admin), id, members(0, admin, developer)).andExpect(status().isOk());
    patchProject(issuer.token(developer), id, SETTINGS).andExpect(status().isForbidden());

    assertThat(output.getAll())
        .contains("project_access_refused", stranger, "authorization_denied", developer);
  }

  @Test
  @Tag("AUDIT-03")
  @Tag("AUDIT-04")
  void recordsWhoChangedPermissions() throws Exception {
    String admin = unique("admin");
    String id = createProject(admin);
    putMembers(issuer.token(admin), id, members(0, admin, unique("dev")))
        .andExpect(status().isOk());

    assertThat(
            database.count(
                "select count(*) from audit_event where project_id = ?::uuid"
                    + " and action_name = 'PROJECT_MEMBERS_CHANGED' and actor_subject = ?",
                id,
                admin))
        .isEqualTo(1);
  }

  @Test
  @Tag("AUTHZ-08")
  @Tag("CONFIG-07")
  @Tag("ARCH-SEC-07")
  void requiresAuthenticationOnEveryEndpoint() throws Exception {
    var endpoints = requestMappingHandlerMapping.getHandlerMethods().keySet();
    assertThat(endpoints).isNotEmpty();
    for (RequestMappingInfo endpoint : endpoints) {
      for (String pattern : endpoint.getPatternValues()) {
        String path = pattern.replaceAll("\\{[^}]+}", UUID.randomUUID().toString());
        for (RequestMethod method : endpoint.getMethodsCondition().getMethods()) {
          mvc.perform(request(HttpMethod.valueOf(method.name()), path))
              .andExpect(status().isUnauthorized());
        }
      }
    }
    mvc.perform(get("/anything-else")).andExpect(status().isUnauthorized());
  }

  @Test
  @Tag("AUTHZ-006")
  @Tag("CONFIG-01")
  @Tag("CONFIG-08")
  @Tag("CONFIG-02")
  void exposesOnlyHealthWithoutToken() throws Exception {
    mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
    mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
    String token = issuer.token(unique("admin"));
    for (String path :
        List.of(
            "/actuator/env",
            "/actuator/metrics",
            "/actuator/heapdump",
            "/v3/api-docs",
            "/swagger-ui.html")) {
      mvc.perform(get(path)).andExpect(status().isUnauthorized());
      perform(get(path), token).andExpect(status().isNotFound());
    }
  }

  @Test
  @Tag("CONFIG-03")
  void allowsNoCrossOriginRequests() throws Exception {
    mvc.perform(
            options("/v1/projects")
                .header("Origin", "https://elsewhere.test")
                .header("Access-Control-Request-Method", "POST"))
        .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
  }

  @Test
  @Tag("CONFIG-04")
  @Tag("CONFIG-09")
  void keepsNoSessionSoCrossSiteRequestsCarryNoCredential() throws Exception {
    MvcResult result =
        perform(get("/v1/projects"), issuer.token(unique("person")))
            .andExpect(status().isOk())
            .andExpect(header().doesNotExist("Set-Cookie"))
            .andReturn();
    assertThat(result.getRequest().getSession(false)).isNull();
    // With no cookie, a state-changing request needs no CSRF token, only the bearer token.
    createProject(unique("admin"));
  }

  @Test
  @Tag("CONFIG-04")
  void refusesStateChangingRequestsThatRideOnCookies() throws Exception {
    mvc.perform(
            post("/v1/projects")
                .cookie(new Cookie("session", "ambient"))
                .contentType("application/json")
                .content("{\"name\":\"" + unique("project") + "\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  @Tag("CONFIG-04")
  void answersStateChangingRequestsWithoutCredentialsAsUnauthenticated() throws Exception {
    mvc.perform(
            post("/v1/projects")
                .contentType("application/json")
                .content("{\"name\":\"" + unique("project") + "\"}"))
        .andExpect(status().isUnauthorized());
  }
}
