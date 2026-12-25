package com.kbi.factory.adapter.in.web.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.command.CodeRequestCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.model.result.CodeOutcome;
import com.kbi.factory.application.port.in.ReadBuildUseCase;
import com.kbi.factory.application.port.in.SubmitCodeUseCase;
import com.kbi.factory.bootstrap.FactoryApplication;
import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.SourceFile;
import com.kbi.factory.support.McpClients;
import com.kbi.factory.support.SoftwareAuthenticator;
import com.kbi.factory.support.TokenIssuer;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.client.McpSyncClient;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * Submitted code built in the sandbox (PRD-009): the factory side, with a stand-in for the runner
 * that claims builds and reports them as the runner does.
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
class SandboxIT extends ConsoleApiTest {

  private static final String ORDER = "src/main/java/app/domain/Order.java";
  private static final String CLAIMS = "/v1/internal/sandbox/claims";
  private static final String RESULT = "/v1/internal/sandbox/builds/{id}/result";

  @Autowired private SubmitCodeUseCase submitCode;
  @Autowired private ReadBuildUseCase builds;
  @LocalServerPort private int port;

  private String project = "";
  private String run = "";

  /** PRD-009 AC-004, AC-005: a failed build goes back to the agent, errors first. */
  @Test
  void returnsFailedBuildToTheAgentAndCompletesThePassingOne() throws Exception {
    AgentTask task = held();
    submit(task, 0, "record Order() {}", List.of("org.apache.commons:commons-text:1.13.0"));
    assertThat(state(project, run)).isEqualTo("FACTORY_RUNNING");

    JsonNode build = claimed();
    assertThat(file(build, "pom.xml")).contains("<artifactId>commons-text</artifactId>");
    assertThat(file(build, ORDER)).isEqualTo("record Order() {}");
    report(build, "FAILED", List.of("ContractApiTest: expected 200 but was 500"), List.of());
    until("WAITING_FOR_AGENT");

    CodeBuild failed = latest();
    assertThat(failed.status()).isEqualTo(BuildStatus.FAILED);
    assertThat(failedAttempts()).isEqualTo(1);
    assertThat(reportThroughTheTool().get("build").get("errors").asString())
        .contains("expected 200 but was 500");

    submit(claim(project, run), 1, "record Order(int quantity) {}", null);
    report(claimed(), "PASSED", List.of(), List.of());
    until("COMPLETED");
    assertThat(metrics.get("kbi.factory.builds.duration").tag("outcome", "passed").timer().count())
        .isGreaterThanOrEqualTo(1);
  }

  /** PRD-009 AC-005. */
  @Test
  void pausesAfterThirdOutageWithoutCountingAgainstTheAgent() throws Exception {
    submit(held(), 0, "record Order() {}", null);

    for (int outage = 1; outage <= 3; outage++) {
      report(claimed(), "OUTAGE", List.of("Docker did not answer"), List.of());
    }
    until("PAUSED");

    assertThat(failedAttempts()).isZero();
    assertThat(latest().status()).isEqualTo(BuildStatus.OUTAGE);
    assertThat(counted("kbi.factory.builds.outages")).isGreaterThanOrEqualTo(3);
  }

  /** PRD-009 AC-003. */
  @Test
  void pausesAndNamesLibraryTheMirrorDoesNotHave() throws Exception {
    submit(held(), 0, "record Order() {}", List.of("com.example:unknown:1.0"));

    report(
        claimed(),
        "LIBRARY_MISSING",
        List.of("The library mirror does not have com.example:unknown:1.0"),
        List.of("com.example:unknown:1.0"));
    until("PAUSED");

    assertThat(Objects.requireNonNull(latest().result()).missingLibraries())
        .containsExactly("com.example:unknown:1.0");
  }

  /** PRD-009 FR-007: only the runner's own tokens open its API, and they open nothing else. */
  @Test
  void refusesEveryoneButTheRunner() throws Exception {
    String body = "{\"holding\":[],\"freeSlots\":1}";

    mvc.perform(post(CLAIMS).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isUnauthorized());
    postJson(issuer.token(developer), body, CLAIMS).andExpect(status().isUnauthorized());
    perform(get("/v1/projects"), runnerToken()).andExpect(status().isUnauthorized());
    postJson(runnerToken(), "{\"holding\":[],\"freeSlots\":0}", CLAIMS)
        .andExpect(status().isNoContent());
    perform(
            put(RESULT, UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content(verdict("PASSED", List.of(), List.of())),
            runnerToken())
        .andExpect(status().isNotFound());
  }

  /** A run with a scaffolded project that the agent holds. */
  private AgentTask held() throws Exception {
    project = project(false);
    SoftwareAuthenticator authenticator = passkey(developer);
    run = waiting(project);
    approve(developer, authenticator, project, run).andExpect(status().isOk());
    until("WAITING_FOR_AGENT");
    return claim(project, run);
  }

  private void until(String state) {
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> {
          jobs.runDueJobs();
          assertThat(state(project, run)).isEqualTo(state);
        });
  }

  private void submit(
      AgentTask task, int baseVersion, String text, @Nullable List<String> libraries) {
    CodeOutcome outcome =
        submitCode.submitCode(
            agent(project),
            new CodeRequestCommand(
                task.run().id(), task.claim().claimId(), UUID.randomUUID(), baseVersion),
            new CodeChange(List.of(new SourceFile(ORDER, text)), List.of(), libraries));
    assertThat(outcome).isInstanceOf(CodeOutcome.Stored.class);
  }

  private String runnerToken() {
    return issuer.sign(
        TokenIssuer.claims("service-account-sandbox").audience("factory-sandbox").build());
  }

  /** Asks as the runner until the factory has queued the build and gives it out. */
  private JsonNode claimed() {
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

  private static String file(JsonNode build, String path) {
    for (JsonNode file : build.get("files")) {
      if (path.equals(file.get("path").asString())) {
        return file.get("text").asString();
      }
    }
    throw new AssertionError("No file " + path);
  }

  private String verdict(String outcome, List<String> errors, List<String> missing) {
    return json.writeValueAsString(
        Map.of("outcome", outcome, "errors", errors, "missingLibraries", missing, "log", "log"));
  }

  private void report(JsonNode build, String outcome, List<String> errors, List<String> missing)
      throws Exception {
    perform(
            put(RESULT, build.get("buildId").asString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(verdict(outcome, errors, missing)),
            runnerToken())
        .andExpect(status().isNoContent());
  }

  private CodeBuild latest() {
    return builds
        .latest(
            new Caller(developer),
            new ProjectId(UUID.fromString(project)),
            new RunId(UUID.fromString(run)))
        .orElseThrow();
  }

  private long failedAttempts() {
    return database.count(
        "select coalesce(sum(failed_attempts), 0) from run_step where run_id = ?::uuid"
            + " and step_name = 'BUILD'",
        run);
  }

  private JsonNode reportThroughTheTool() {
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
