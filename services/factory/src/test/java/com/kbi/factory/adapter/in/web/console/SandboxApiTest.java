package com.kbi.factory.adapter.in.web.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.command.CodeRequestCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.model.result.CodeOutcome;
import com.kbi.factory.application.port.in.ReadBuildUseCase;
import com.kbi.factory.application.port.in.SubmitCodeUseCase;
import com.kbi.factory.bootstrap.FactoryApplication;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.support.McpClients;
import com.kbi.factory.support.SoftwareAuthenticator;
import com.kbi.factory.support.Submissions;
import com.kbi.factory.support.TokenIssuer;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.client.McpSyncClient;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * The factory side of the sandbox, with a stand-in for the runner that claims builds and reports
 * them as the runner does.
 */
@SpringBootTest(
    classes = FactoryApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "factory.features.projects=true",
      "factory.features.specs=true",
      "factory.features.runs=true",
      "factory.storage.purge-cron=-",
      "factory.runs.worker=false"
    })
@TestPropertySource(
    properties = {
      "factory.features.mcp=true",
      "factory.features.design-stages=true",
      "factory.features.console=true",
      "factory.features.scaffolding=true",
      "factory.features.code-submission=true",
      "factory.features.sandbox=true",
      "factory.sandbox.poll-delay=100ms",
      "factory.sandbox.retry-delay=100ms",
      "factory.console.public-url=" + ConsoleApiTest.ORIGIN,
      "factory.mcp.public-url=https://factory.test",
      "factory.identity.client-secret=test-secret",
      "factory.identity.token-uri=http://localhost:1/token",
      "factory.identity.admin-uri=http://localhost:1/admin"
    })
abstract class SandboxApiTest extends ConsoleApiTest {

  protected static final String ORDER = "src/main/java/app/domain/Order.java";
  protected static final String CLAIMS = "/v1/internal/sandbox/claims";
  protected static final String RESULT = "/v1/internal/sandbox/builds/{id}/result";

  @Autowired protected SubmitCodeUseCase submitCode;
  @Autowired private ReadBuildUseCase builds;
  @LocalServerPort protected int port;

  protected String project = "";
  protected String run = "";

  /** A run with a scaffolded project that the agent holds. */
  protected AgentTask held() throws Exception {
    return held(answeredSpec());
  }

  protected AgentTask held(Map<String, Object> spec) throws Exception {
    project = newProject();
    SoftwareAuthenticator authenticator = passkey(developer);
    run = waiting(project, spec, Submissions.CONTRACT);
    approve(developer, authenticator, project, run).andExpect(status().isOk());
    until("WAITING_FOR_AGENT");
    return claim(project, run);
  }

  /** The project that the next run belongs to. */
  protected String newProject() throws Exception {
    return project(false);
  }

  protected void until(String state) {
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> {
          jobs.runDueJobs();
          assertThat(state(project, run)).isEqualTo(state);
        });
  }

  protected void submit(AgentTask task, int baseVersion, CodeChange change) {
    CodeOutcome outcome =
        submitCode.submitCode(
            agent(project),
            new CodeRequestCommand(
                task.run().id(), task.claim().claimId(), UUID.randomUUID(), baseVersion),
            change);
    assertThat(outcome).isInstanceOf(CodeOutcome.Stored.class);
  }

  protected String runnerToken() {
    return issuer.sign(
        TokenIssuer.claims("service-account-sandbox").audience("factory-sandbox").build());
  }

  /** Asks as the runner until the factory has queued the build and gives it out. */
  protected JsonNode claimed() {
    return await()
        .atMost(Duration.ofSeconds(20))
        .until(
            () -> {
              jobs.runDueJobs();
              MvcResult result =
                  postJson(runnerToken(), "{\"holding\":[],\"freeSlots\":1}", CLAIMS).andReturn();
              return result.getResponse().getStatus() == 200
                  ? Optional.of(body(result))
                  : Optional.<JsonNode>empty();
            },
            Optional::isPresent)
        .orElseThrow();
  }

  protected static String file(JsonNode build, String path) {
    for (JsonNode file : build.get("files")) {
      if (path.equals(file.get("path").asString())) {
        return file.get("text").asString();
      }
    }
    throw new AssertionError("No file " + path);
  }

  protected String verdict(String outcome, List<String> errors, List<String> missing) {
    return json.writeValueAsString(
        Map.of("outcome", outcome, "errors", errors, "missingLibraries", missing, "log", "log"));
  }

  protected void report(JsonNode build, String outcome, List<String> errors, List<String> missing)
      throws Exception {
    send(build, verdict(outcome, errors, missing));
  }

  /** Reports a build as the runner does, and checks the exchange against the contract. */
  protected void send(JsonNode build, Map<String, Object> result) throws Exception {
    send(build, json.writeValueAsString(result));
  }

  private void send(JsonNode build, String result) throws Exception {
    perform(
            put(RESULT, build.get("buildId").asString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(result),
            runnerToken())
        .andExpect(status().isNoContent());
  }

  protected CodeBuild latest() {
    return builds
        .latest(
            new Caller(developer),
            new ProjectId(UUID.fromString(project)),
            new RunId(UUID.fromString(run)))
        .orElseThrow();
  }

  protected long failedAttempts() {
    return database.count(
        "select coalesce(sum(failed_attempts), 0) from run_step where run_id = ?::uuid"
            + " and step_name = 'BUILD'",
        run);
  }

  protected JsonNode reportThroughTheTool() {
    URI server = URI.create("http://localhost:" + port + "/mcp/projects/" + project);
    String token =
        issuer.sign(
            TokenIssuer.claims(developer)
                .audience("factory-mcp")
                .claim("scope", "openid project:" + project)
                .claim("sid", "session")
                .build());
    McpSyncClient client = McpClients.client(server, token);
    McpSchema.CallToolResult result =
        client.tool("get_report").arguments(Map.of("runId", run)).call();
    return json.readTree(((McpSchema.TextContent) result.content().get(0)).text());
  }
}
