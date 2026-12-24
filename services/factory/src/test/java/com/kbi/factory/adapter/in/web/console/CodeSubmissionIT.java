package com.kbi.factory.adapter.in.web.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.command.CodePartCommand;
import com.kbi.factory.application.model.command.CodeRequestCommand;
import com.kbi.factory.application.model.query.TaskQuery;
import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.model.result.CodeOutcome;
import com.kbi.factory.application.port.in.DiscardCodeUploadsUseCase;
import com.kbi.factory.application.port.in.ExpireClaimsUseCase;
import com.kbi.factory.application.port.in.ReadProjectFilesUseCase;
import com.kbi.factory.application.port.in.SubmitCodeUseCase;
import com.kbi.factory.bootstrap.FactoryApplication;
import com.kbi.factory.domain.exception.ClaimNotHeldException;
import com.kbi.factory.domain.exception.ProjectFileNotFoundException;
import com.kbi.factory.domain.exception.RequestIdReusedException;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.SourceFile;
import com.kbi.factory.support.McpClients;
import com.kbi.factory.support.SoftwareAuthenticator;
import com.kbi.factory.support.TokenIssuer;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.client.McpSyncClient;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/** The agent's code, stored as exact versions against the real database (PRD-008). */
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
      // Only the test discards uploads.
      "factory.submissions.upload-purge-interval=24h",
      "factory.console.public-url=" + ConsoleApiTest.ORIGIN,
      "factory.mcp.public-url=https://factory.test",
      "factory.identity.client-secret=test-secret",
      "factory.identity.token-uri=http://localhost:1/token",
      "factory.identity.admin-uri=http://localhost:1/admin"
    })
class CodeSubmissionIT extends ConsoleApiTest {

  private static final String ORDER = "src/main/java/app/domain/Order.java";
  private static final String ORDER_TEST = "src/test/java/app/domain/OrderTest.java";

  @Autowired private SubmitCodeUseCase submitCode;
  @Autowired private DiscardCodeUploadsUseCase uploads;
  @Autowired private ExpireClaimsUseCase expireClaims;
  @Autowired private ReadProjectFilesUseCase files;
  @LocalServerPort private int port;

  private String project = "";
  private String run = "";

  /** A run with a scaffolded project that the agent holds. */
  private AgentTask held() throws Exception {
    project = project(false);
    SoftwareAuthenticator authenticator = passkey(developer);
    run = waiting(project);
    approve(developer, authenticator, project, run).andExpect(status().isOk());
    for (int i = 0; i < 20 && !"WAITING_FOR_AGENT".equals(state(project, run)); i++) {
      jobs.runDueJobs();
    }
    assertThat(state(project, run)).isEqualTo("WAITING_FOR_AGENT");
    return claim(project, run);
  }

  private static CodeRequestCommand request(AgentTask task, int baseVersion) {
    return new CodeRequestCommand(
        task.run().id(), task.claim().claimId(), UUID.randomUUID(), baseVersion);
  }

  private static CodeChange order(String text) {
    return new CodeChange(List.of(new SourceFile(ORDER, text)), List.of(), null);
  }

  private CodeOutcome submit(CodeRequestCommand request, CodeChange change) {
    return submitCode.submitCode(agent(project), request, change);
  }

  private CodeOutcome send(CodeRequestCommand request, int number, List<String> parts) {
    return submitCode.submitCodePart(
        agent(project),
        request,
        new CodePartCommand(
            number, parts.size(), sha256(String.join("", parts)), parts.get(number - 1)));
  }

  private static String sha256(String text) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private long stored(String table) {
    return database.count("select count(*) from " + table + " where project_id = ?::uuid", project);
  }

  private String read(String path) {
    return files
        .read(agent(project).caller(), new ProjectId(UUID.fromString(project)), path)
        .text();
  }

  /** PRD-008 AC-001. */
  @Test
  void keepsChangesDeletionsLibrariesAndRuleNamesAsOneVersion() throws Exception {
    final double accepted = counted("kbi.factory.code.submissions");
    AgentTask task = held();
    assertThat(task.codeVersion()).isZero();

    CodeOutcome first =
        submit(
            request(task, 0),
            new CodeChange(
                List.of(
                    new SourceFile(ORDER, "record Order() {}"),
                    new SourceFile(ORDER_TEST, "@Tag(\"BR-001\") class OrderTest {}")),
                List.of("README.md"),
                List.of("org.example:money:1.2")));

    assertThat(first).isEqualTo(new CodeOutcome.Stored(1, List.of("BR-001")));
    assertThat(stored("code_version")).isEqualTo(1);
    assertThat(stored("code_file")).isEqualTo(3);
    assertThat(
            database.count(
                "select count(*) from code_version where project_id = ?::uuid and libraries ="
                    + " 'org.example:money:1.2' and rules = 'BR-001' and base_version = 0",
                project))
        .isEqualTo(1);
    assertThat(counted("kbi.factory.code.submissions")).isEqualTo(accepted + 1);
    assertThat(state(project, run)).isEqualTo("AGENT_WORKING");

    AgentTask next =
        tasks
            .getTask(agent(project), new TaskQuery(task.run().id(), task.claim().claimId()))
            .orElseThrow();

    assertThat(next.codeVersion()).isEqualTo(1);
    assertThat(next.files())
        .contains("code/1/" + ORDER, "scaffold/" + run + "/pom.xml")
        .doesNotContain("scaffold/" + run + "/README.md", "code/1/README.md");
    assertThat(read("code/1/" + ORDER)).isEqualTo("record Order() {}");
    assertThatExceptionOfType(ProjectFileNotFoundException.class)
        .isThrownBy(() -> read("code/1/README.md"));

    assertThat(submit(request(task, 1), order("record Order(int quantity) {}")))
        .isEqualTo(new CodeOutcome.Stored(2, List.of("BR-001")));
    assertThat(read("code/1/" + ORDER)).isEqualTo("record Order() {}");
    assertThat(read("code/2/" + ORDER)).isEqualTo("record Order(int quantity) {}");
  }

  /** PRD-008 AC-002. */
  @Test
  void storesNothingOfSubmissionsThatTouchLockedOrOutsidePaths() throws Exception {
    final double refused = counted("kbi.factory.code.refused");
    AgentTask task = held();

    for (String path : List.of(".github/workflows/pull-request.yml", "../outside.java")) {
      CodeOutcome outcome =
          submit(
              request(task, 0),
              new CodeChange(
                  List.of(new SourceFile(ORDER, "record Order() {}"), new SourceFile(path, "text")),
                  List.of(),
                  null));
      assertThat(outcome).as(path).isInstanceOf(CodeOutcome.Refused.class);
    }

    assertThat(stored("code_version")).isZero();
    assertThat(stored("code_file")).isZero();
    assertThat(counted("kbi.factory.code.refused")).isEqualTo(refused + 2);
  }

  @Test
  void refusesChangesAgainstAnotherBaseAndTooMuchInOnePiece() throws Exception {
    AgentTask task = held();

    assertThat(submit(request(task, 3), order("x")))
        .isInstanceOfSatisfying(
            CodeOutcome.Refused.class,
            outcome -> assertThat(outcome.errors().get(0).location()).isEqualTo("baseVersion"));
    assertThat(submit(request(task, 0), order("x".repeat(1024 * 1024))))
        .isInstanceOf(CodeOutcome.Refused.class);
    assertThat(submit(request(task, 0), new CodeChange(List.of(), List.of(), null)))
        .isInstanceOf(CodeOutcome.Refused.class);
    assertThat(stored("code_version")).isZero();
  }

  /** PRD-008 AC-004. */
  @Test
  void answersRepeatedRequestsWithTheFirstVersion() throws Exception {
    AgentTask task = held();
    CodeRequestCommand request = request(task, 0);
    CodeOutcome first = submit(request, order("record Order() {}"));

    assertThat(submit(request, order("record Order() {}"))).isEqualTo(first);
    assertThatExceptionOfType(RequestIdReusedException.class)
        .isThrownBy(() -> submit(request, order("record Other() {}")));
    assertThat(stored("code_version")).isEqualTo(1);
  }

  /** PRD-008 AC-003, AC-004. */
  @Test
  void takesEffectWhenEveryPartHasArrivedAndOnlyOnce() throws Exception {
    AgentTask task = held();
    CodeRequestCommand request = request(task, 0);
    List<String> parts =
        List.of("{\"files\":[{\"path\":\"" + ORDER + "\",\"content\":\"record", " Order() {}\"}]}");

    assertThat(send(request, 1, parts)).isEqualTo(new CodeOutcome.Incomplete(List.of(2)));
    assertThat(send(request, 1, parts)).isEqualTo(new CodeOutcome.Incomplete(List.of(2)));
    assertThat(stored("code_version")).isZero();

    CodeOutcome complete = send(request, 2, parts);

    assertThat(complete).isEqualTo(new CodeOutcome.Stored(1, List.of()));
    assertThat(send(request, 2, parts)).isEqualTo(complete);
    assertThat(send(request, 1, parts)).isEqualTo(complete);
    assertThat(stored("code_version")).isEqualTo(1);
    assertThat(stored("code_upload")).isZero();
    assertThat(read("code/1/" + ORDER)).isEqualTo("record Order() {}");
  }

  /** PRD-008 AC-003. */
  @Test
  void discardsUploadsThatStayIncompleteForAnHour() throws Exception {
    AgentTask task = held();
    send(request(task, 0), 1, List.of("{", "}"));

    clock.advance(Duration.ofMinutes(59));
    uploads.discardStaleUploads();
    assertThat(stored("code_upload")).isEqualTo(1);

    clock.advance(Duration.ofMinutes(2));
    uploads.discardStaleUploads();
    assertThat(stored("code_upload")).isZero();
    assertThat(stored("code_version")).isZero();
  }

  @Test
  void keepsOneUploadPerRunAndRefusesPartsThatDoNotAddUp() throws Exception {
    AgentTask task = held();
    CodeRequestCommand abandoned = request(task, 0);
    send(abandoned, 1, List.of("{", "}"));
    CodeRequestCommand request = request(task, 0);
    CodePartCommand first = new CodePartCommand(1, 2, sha256("{}"), "{");

    assertThat(submitCode.submitCodePart(agent(project), request, first))
        .isInstanceOf(CodeOutcome.Incomplete.class);
    assertThat(stored("code_upload")).isEqualTo(1);
    assertThatExceptionOfType(RequestIdReusedException.class)
        .isThrownBy(() ->
            submitCode.submitCodePart(
                agent(project), request, new CodePartCommand(1, 2, sha256("{}"), "[")));
    assertThat(
            submitCode.submitCodePart(
                agent(project), request, new CodePartCommand(2, 2, sha256("{}"), "]")))
        .isInstanceOfSatisfying(
            CodeOutcome.Refused.class,
            outcome -> assertThat(outcome.errors().get(0).location()).isEqualTo("part/digest"));
    assertThat(stored("code_upload")).isZero();
    assertThat(
            submitCode.submitCodePart(
                agent(project), request, new CodePartCommand(3, 2, sha256("{}"), "]")))
        .isInstanceOf(CodeOutcome.Refused.class);
  }

  /** PRD-008 AC-005. */
  @Test
  void acceptsLateWorkWhileNobodyElseHasClaimedTheRun() throws Exception {
    final AgentTask task = held();
    clock.advance(Duration.ofMinutes(16));
    expireClaims.expireClaims();
    assertThat(state(project, run)).isEqualTo("WAITING_FOR_AGENT");

    assertThat(submit(request(task, 0), order("record Order() {}")))
        .isEqualTo(new CodeOutcome.Stored(1, List.of()));
    assertThat(state(project, run)).isEqualTo("AGENT_WORKING");

    // Expired, and not yet returned to the queue.
    clock.advance(Duration.ofMinutes(16));
    assertThat(submit(request(task, 1), order("record Order(int quantity) {}")))
        .isEqualTo(new CodeOutcome.Stored(2, List.of()));
  }

  /** PRD-008 AC-005. */
  @Test
  void refusesLateWorkOnceTheRunWasClaimedAgain() throws Exception {
    final AgentTask task = held();
    clock.advance(Duration.ofMinutes(16));
    expireClaims.expireClaims();
    claim(project, run);

    assertThatExceptionOfType(ClaimNotHeldException.class)
        .isThrownBy(() -> submit(request(task, 0), order("x")));

    // Also when the second claim has expired as well.
    clock.advance(Duration.ofMinutes(16));
    expireClaims.expireClaims();
    assertThatExceptionOfType(ClaimNotHeldException.class)
        .isThrownBy(() -> submit(request(task, 0), order("x")));
    assertThat(stored("code_version")).isZero();
  }

  /** PRD-008 AC-001, AC-002: the same through the tool an agent calls. */
  @Test
  void takesCodeThroughItsTool() throws Exception {
    AgentTask task = held();
    URI server = URI.create("http://localhost:" + port + "/mcp/projects/" + project);
    Map<String, Object> claim =
        Map.of("runId", run, "claimId", task.claim().claimId().value().toString());

    McpSyncClient client = McpClients.client(server, mcpToken());
    JsonNode stored =
        json.readTree(
            text(
                call(
                    client,
                    claim,
                    Map.of(
                        "baseVersion",
                        0,
                        "files",
                        List.of(Map.of("path", ORDER, "content", "record Order() {}"))))));
    McpSchema.CallToolResult locked =
        call(client, claim, Map.of("baseVersion", 1, "deletions", List.of("pom.xml")));
    JsonNode waiting =
        json.readTree(
            text(
                call(
                    client,
                    claim,
                    Map.of(
                        "baseVersion",
                        1,
                        "part",
                        Map.of("number", 1, "total", 2, "digest", sha256("{}"), "data", "{")))));

    assertThat(stored.get("codeVersion").asInt()).isEqualTo(1);
    assertThat(locked.isError()).isTrue();
    assertThat(text(locked)).contains("locked");
    assertThat(waiting.get("missingParts").get(0).asInt()).isEqualTo(2);
  }

  private String mcpToken() {
    return issuer.sign(
        TokenIssuer.claims(developer)
            .audience("factory-mcp")
            .claim("scope", "openid project:" + project)
            .claim("sid", "session")
            .build());
  }

  private static McpSchema.CallToolResult call(
      McpSyncClient client, Map<String, Object> claim, Map<String, Object> more) {
    Map<String, Object> arguments = new HashMap<>(claim);
    arguments.putAll(more);
    arguments.put("requestId", UUID.randomUUID().toString());
    return client.tool("submit_code").arguments(arguments).call();
  }

  private static String text(McpSchema.CallToolResult result) {
    return ((McpSchema.TextContent) result.content().get(0)).text();
  }
}
