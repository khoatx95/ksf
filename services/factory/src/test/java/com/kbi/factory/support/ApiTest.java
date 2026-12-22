package com.kbi.factory.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.bootstrap.FactoryApplication;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The whole application on MockMvc, with the real database and token validation. */
@SpringBootTest(
    classes = FactoryApplication.class,
    properties = {
      "factory.features.projects=true",
      "factory.features.specs=true",
      "factory.features.runs=true",
      // No scheduled run interferes with a test; the purge and queue tests start it themselves.
      "factory.storage.purge-cron=-",
      "factory.runs.worker=false"
    })
@AutoConfigureMockMvc
@AutoConfigureMetrics
@AutoConfigureTracing(export = false)
public abstract class ApiTest {

  @Autowired protected MockMvc mvc;
  @Autowired protected JsonMapper json;

  protected final TokenIssuer issuer = TokenIssuer.shared();
  protected final Database database = Database.shared();

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    Database.shared().register(registry);
    TokenIssuer.shared().register(registry);
    ObjectStorage.shared().register(registry);
  }

  /** A subject or name no other test uses, so tests do not depend on each other. */
  protected static String unique(String prefix) {
    return prefix + "-" + UUID.randomUUID().toString().substring(0, 12);
  }

  /** The request carrying the token as its bearer credential. */
  protected static MockHttpServletRequestBuilder as(
      MockHttpServletRequestBuilder request, String token) {
    return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
  }

  /** Sends the request with the token. */
  protected ResultActions perform(MockHttpServletRequestBuilder request, String token)
      throws Exception {
    return mvc.perform(as(request, token));
  }

  /** Asks to create a project. */
  protected ResultActions postProject(String token, String body) throws Exception {
    return perform(
        post("/v1/projects").contentType(MediaType.APPLICATION_JSON).content(body), token);
  }

  /** Asks to change the settings of a project. */
  protected ResultActions patchProject(String token, String id, String body) throws Exception {
    return perform(
        patch("/v1/projects/{id}", id).contentType(MediaType.APPLICATION_JSON).content(body),
        token);
  }

  /** Asks to replace the members of a project. */
  protected ResultActions putMembers(String token, String id, String body) throws Exception {
    return perform(
        put("/v1/projects/{id}/members", id).contentType(MediaType.APPLICATION_JSON).content(body),
        token);
  }

  /** Reads one project. */
  protected ResultActions getProject(String token, String id) throws Exception {
    return perform(get("/v1/projects/{id}", id), token);
  }

  /** Creates a project whose administrator is {@code subject}; returns its ID. */
  protected String createProject(String subject) throws Exception {
    MvcResult result =
        postProject(issuer.token(subject), "{\"name\":\"" + unique("project") + "\"}")
            .andExpect(status().isCreated())
            .andReturn();
    return body(result).get("id").asString();
  }

  /** A project in which {@code admin} administers and {@code developer} develops and approves. */
  protected String projectWithTeam(String admin, String developer) throws Exception {
    String id = createProject(admin);
    putMembers(
            issuer.token(admin),
            id,
            "{\"version\":0,\"members\":[{\"subject\":\""
                + admin
                + "\",\"roles\":[\"ADMINISTRATOR\"]},{\"subject\":\""
                + developer
                + "\",\"roles\":[\"DEVELOPER\",\"APPROVER\"]}]}")
        .andExpect(status().isOk());
    return id;
  }

  /** Submits an input as the developer and returns its version number. */
  protected int submitInput(String developer, String projectId) throws Exception {
    MvcResult result =
        perform(
                post("/v1/projects/{id}/inputs", projectId)
                    .contentType("text/markdown")
                    .content("# Input"),
                issuer.token(developer))
            .andExpect(status().isCreated())
            .andReturn();
    return body(result).get("version").asInt();
  }

  /** A member list in which one person administers and develops. */
  protected static String administratorAndDeveloper(long version, String subject) {
    return "{\"version\":"
        + version
        + ",\"members\":[{\"subject\":\""
        + subject
        + "\",\"roles\":[\"ADMINISTRATOR\",\"DEVELOPER\"]}]}";
  }

  /** A members request that keeps {@code administrator} and adds the others as developers. */
  protected static String members(long version, String administrator, String... developers) {
    StringBuilder body =
        new StringBuilder("{\"version\":")
            .append(version)
            .append(",\"members\":[{\"subject\":\"")
            .append(administrator)
            .append("\",\"roles\":[\"ADMINISTRATOR\"]}");
    for (String developer : developers) {
      body.append(",{\"subject\":\"").append(developer).append("\",\"roles\":[\"DEVELOPER\"]}");
    }
    return body.append("]}").toString();
  }

  /** The response body as JSON. */
  protected JsonNode body(MvcResult result) throws Exception {
    return json.readTree(result.getResponse().getContentAsString());
  }

  /** How many audit events the project has. */
  protected long auditEvents(String projectId) {
    return database.count("select count(*) from audit_event where project_id = ?::uuid", projectId);
  }
}
