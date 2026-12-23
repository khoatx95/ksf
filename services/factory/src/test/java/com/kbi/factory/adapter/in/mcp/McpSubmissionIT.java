package com.kbi.factory.adapter.in.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.application.model.command.CreateProjectCommand;
import com.kbi.factory.application.model.command.SetProjectMembersCommand;
import com.kbi.factory.application.model.command.SubmitInputCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.in.CreateProjectUseCase;
import com.kbi.factory.application.port.in.RunDueJobsUseCase;
import com.kbi.factory.application.port.in.SetProjectMembersUseCase;
import com.kbi.factory.application.port.in.SubmitInputUseCase;
import com.kbi.factory.bootstrap.FactoryApplication;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.ProjectRole;
import com.kbi.factory.support.Concurrently;
import com.kbi.factory.support.Database;
import com.kbi.factory.support.McpClients;
import com.kbi.factory.support.ObjectStorage;
import com.kbi.factory.support.Submissions;
import com.kbi.factory.support.TokenIssuer;
import io.micrometer.core.instrument.MeterRegistry;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.client.McpSyncClient;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** An agent submits a spec and a design through MCP, against the real database (PRD-005). */
@SpringBootTest(
    classes = FactoryApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "factory.features.projects=true",
      "factory.features.specs=true",
      "factory.features.runs=true",
      "factory.features.mcp=true",
      "factory.features.design-stages=true",
      "factory.runs.worker=false",
      "factory.storage.purge-cron=-",
      "factory.mcp.public-url=https://factory.test",
      "factory.mcp.requests-per-minute=10000",
      "factory.identity.client-secret=test-secret",
      "factory.identity.token-uri=http://localhost:1/token",
      "factory.identity.admin-uri=http://localhost:1/admin"
    })
@AutoConfigureMetrics
class McpSubmissionIT {

  private static final Database DATABASE = Database.shared();
  private static final TokenIssuer ISSUER = TokenIssuer.shared();
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @LocalServerPort private int port;
  @Autowired private CreateProjectUseCase createProject;
  @Autowired private SetProjectMembersUseCase setMembers;
  @Autowired private SubmitInputUseCase submitInput;
  @Autowired private RunDueJobsUseCase jobs;
  @Autowired private MeterRegistry metrics;

  private final String developer = "dev-" + UUID.randomUUID();
  private final String admin = "admin-" + UUID.randomUUID();
  private String project = "";

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    DATABASE.register(registry);
    ISSUER.register(registry);
    ObjectStorage.shared().register(registry);
  }

  @BeforeEach
  void newProject() {
    Caller creator = new Caller(admin);
    Project created =
        createProject.create(
            creator, new CreateProjectCommand(new ProjectName("s-" + UUID.randomUUID()), false));
    setMembers.setMembers(
        creator,
        new SetProjectMembersCommand(
            created.id(),
            0,
            List.of(
                new Member(admin, Set.of(ProjectRole.ADMINISTRATOR)),
                new Member(developer, Set.of(ProjectRole.DEVELOPER)))));
    submitInput.submit(
        new Caller(developer),
        new SubmitInputCommand(
            created.id(), Content.wrap("# Orders".getBytes(StandardCharsets.UTF_8))));
    project = created.id().value().toString();
  }

  private McpSyncClient agent() {
    URI server = URI.create("http://localhost:" + port + "/mcp/projects/" + project);
    return McpClients.client(
        server,
        ISSUER.sign(
            TokenIssuer.claims(developer)
                .audience("factory-mcp")
                .claim("scope", "openid project:" + project)
                .claim("sid", "session")
                .build()));
  }

  private static McpSchema.CallToolResult call(
      McpSyncClient client, String tool, Map<String, Object> arguments) {
    return client.tool(tool).arguments(arguments).call();
  }

  private static String text(McpSchema.CallToolResult result) {
    return ((McpSchema.TextContent) result.content().get(0)).text();
  }

  private static JsonNode answer(McpSyncClient client, String tool, Map<String, Object> arguments) {
    McpSchema.CallToolResult result = call(client, tool, arguments);
    assertThat(result.isError()).as(text(result)).isFalse();
    return JSON.readTree(text(result));
  }

  private static String refusal(McpSyncClient client, String tool, Map<String, Object> arguments) {
    McpSchema.CallToolResult result = call(client, tool, arguments);
    assertThat(result.isError()).as(text(result)).isTrue();
    return text(result);
  }

  /** A run the agent holds. */
  private record Held(String runId, String claimId) {

    private Map<String, Object> with(Map<String, Object> more) {
      Map<String, Object> arguments = new HashMap<>(more);
      arguments.put("runId", runId);
      arguments.put("claimId", claimId);
      return arguments;
    }
  }

  private static Held claim(McpSyncClient client) {
    answer(client, "start_run", Map.of("inputVersion", 1));
    JsonNode task = answer(client, "get_task", Map.of());
    return new Held(task.get("runId").asString(), task.get("claimId").asString());
  }

  private static Map<String, Object> spec(Held held) {
    return held.with(Map.of("requestId", UUID.randomUUID().toString(), "spec", Submissions.spec()));
  }

  private static Map<String, Object> design(Held held, int specVersion, String openApi) {
    return held.with(
        Map.of(
            "requestId",
            UUID.randomUUID().toString(),
            "specVersion",
            specVersion,
            "openapi",
            openApi,
            "migrations",
            List.of(Map.of("name", "V1__create_order.sql", "sql", Submissions.MIGRATION))));
  }

  private String state(McpSyncClient client, Held held) {
    return answer(client, "get_report", Map.of("runId", held.runId())).get("state").asString();
  }

  private long stored(String table) {
    return DATABASE.count("select count(*) from " + table + " where project_id = ?::uuid", project);
  }

  private double counted(String name, String kind) {
    var counter = metrics.find(name).tag("kind", kind).counter();
    return counter == null ? 0 : counter.count();
  }

  private static String read(McpSyncClient client, String path) {
    return text(call(client, "read_files", Map.of("paths", List.of(path))));
  }

  @Test
  void movesTheRunToWaitingForApprovalAfterSpecAndDesign() {
    final double specs = counted("kbi.factory.submissions.accepted", "spec");
    McpSyncClient client = agent();
    assertThat(client.tools().list().tools())
        .extracting(McpSchema.Tool::name)
        .contains("submit_spec", "submit_design")
        .hasSize(7);
    Held held = claim(client);

    JsonNode spec = answer(client, "submit_spec", spec(held));
    assertThat(spec.get("specVersion").asInt()).isEqualTo(1);
    // AC-005: what nobody answered yet shows.
    assertThat(spec.get("unansweredQuestions").size()).isEqualTo(1);
    assertThat(read(client, "spec/1")).contains(Submissions.UNANSWERED, "\"answer\":\"\"");
    assertThat(state(client, held)).isEqualTo("AGENT_WORKING");

    JsonNode task = answer(client, "get_task", Map.of("claimId", held.claimId()));
    assertThat(task.get("task").asString()).contains("spec version 1");
    assertThat(task.get("files").toString()).contains("spec/1", "rules/spec-schema.json");
    assertThat(read(client, "rules/spec-schema.json")).contains("openQuestions");

    JsonNode design = answer(client, "submit_design", design(held, 1, Submissions.CONTRACT));
    assertThat(design.get("designVersion").asInt()).isEqualTo(1);
    jobs.runDueJobs();
    assertThat(state(client, held)).isEqualTo("WAITING_FOR_APPROVAL");

    assertThat(read(client, "design/1/openapi.yaml")).contains("getOrder");
    assertThat(read(client, "design/1/db/migration/V1__create_order.sql"))
        .contains("customer_order");
    assertThat(client.resource("factory://design/1/openapi.yaml").read().contents()).isNotEmpty();
    assertThat(counted("kbi.factory.submissions.accepted", "spec")).isEqualTo(specs + 1);
    assertThat(
            DATABASE.count(
                "select count(*) from audit_event where project_id = ?::uuid and action_name in"
                    + " ('SPEC_SUBMITTED', 'DESIGN_SUBMITTED')",
                project))
        .isEqualTo(2);
  }

  @Test
  void refusesAnInvalidDesignWithItsLocationAndKeepsWaitingForOne() {
    final double rejected = counted("kbi.factory.submissions.rejected", "design");
    McpSyncClient client = agent();
    Held held = claim(client);
    assertThat(refusal(client, "submit_design", design(held, 1, Submissions.CONTRACT)))
        .contains("SUBMISSION_REJECTED", "has no spec yet");
    answer(client, "submit_spec", spec(held));

    String contract = Submissions.CONTRACT.replace("  version: \"1\"\n", "");
    assertThat(refusal(client, "submit_design", design(held, 1, contract)))
        .contains("SUBMISSION_REJECTED", "openapi.yaml#/info", "version");
    assertThat(refusal(client, "submit_design", design(held, 2, Submissions.CONTRACT)))
        .contains("specVersion");
    assertThat(state(client, held)).isEqualTo("AGENT_WORKING");
    assertThat(stored("design_version")).isZero();
    assertThat(stored("design_file")).isZero();
    assertThat(counted("kbi.factory.submissions.rejected", "design")).isEqualTo(rejected + 3);
  }

  @Test
  @Tag("IDEM-001")
  @Tag("IDEM-005")
  @Tag("IDEM-006")
  void storesOneVersionPerRequestId() {
    McpSyncClient client = agent();
    Held held = claim(client);
    Map<String, Object> invalid = new HashMap<>(spec(held));
    invalid.put("spec", Map.of());
    assertThat(refusal(client, "submit_spec", invalid)).contains("SUBMISSION_REJECTED", "spec#");
    // A refused request stored nothing, so its ID can be used for the corrected spec.
    invalid.put("spec", Submissions.spec());

    JsonNode first = answer(client, "submit_spec", invalid);
    JsonNode again = answer(client, "submit_spec", invalid);
    assertThat(again).isEqualTo(first);
    assertThat(stored("spec_version")).isEqualTo(1);

    invalid.put("spec", changed());
    assertThat(refusal(client, "submit_spec", invalid)).contains("REQUEST_ID_REUSED");

    Map<String, Object> design = design(held, 1, Submissions.CONTRACT);
    JsonNode sent = answer(client, "submit_design", design);
    // The claim ended with the first request; the resend still gets its answer.
    assertThat(answer(client, "submit_design", design)).isEqualTo(sent);
    assertThat(stored("design_version")).isEqualTo(1);
    assertThat(stored("design_file")).isEqualTo(2);
  }

  private static Map<String, Object> changed() {
    Map<String, Object> spec = new HashMap<>(Submissions.spec());
    spec.put("assumptions", List.of("Two shops."));
    return spec;
  }

  @Test
  @Tag("IDEM-003")
  void storesOneVersionForIdenticalRequestsAtTheSameTime() throws Exception {
    McpSyncClient client = agent();
    Held held = claim(client);
    Map<String, Object> spec = spec(held);
    assertThat(atOnce(client, "submit_spec", spec)).containsOnly(false);
    assertThat(stored("spec_version")).isEqualTo(1);

    Map<String, Object> design = design(held, 1, Submissions.CONTRACT);
    assertThat(atOnce(client, "submit_design", design)).containsOnly(false);
    assertThat(stored("design_version")).isEqualTo(1);
    assertThat(DATABASE.count("select count(*) from run_job where run_id = ?::uuid", held.runId()))
        .isEqualTo(1);
  }

  private static List<Boolean> atOnce(
      McpSyncClient client, String tool, Map<String, Object> arguments) throws Exception {
    List<Callable<Boolean>> calls = new ArrayList<>();
    for (int i = 0; i < 6; i++) {
      calls.add(() -> Boolean.TRUE.equals(call(client, tool, arguments).isError()));
    }
    return Concurrently.run(calls);
  }

  @Test
  void refusesSubmissionsWithoutTheClaim() {
    McpSyncClient client = agent();
    Held held = claim(client);
    Held other = new Held(held.runId(), UUID.randomUUID().toString());

    assertThat(refusal(client, "submit_spec", spec(other))).contains("CLAIM_NOT_HELD");
    Map<String, Object> sent = spec(held);
    answer(client, "submit_spec", sent);
    Map<String, Object> copied = new HashMap<>(sent);
    copied.put("claimId", other.claimId());
    assertThat(refusal(client, "submit_spec", copied)).contains("CLAIM_NOT_HELD");
    assertThat(refusal(client, "submit_design", design(other, 1, Submissions.CONTRACT)))
        .contains("CLAIM_NOT_HELD");
    assertThat(stored("spec_version")).isEqualTo(1);
    assertThat(stored("design_version")).isZero();
  }

  @Test
  void answersForOneMebibyteWithinFiveSeconds() {
    StringBuilder contract =
        new StringBuilder("openapi: 3.1.0\ninfo: {title: big, version: '1'}\npaths:\n");
    for (int i = 0; contract.length() < 500_000; i++) {
      contract
          .append("  /things")
          .append(i)
          .append(":\n    get:\n      operationId: get")
          .append(i)
          .append("\n      responses:\n        '200':\n          description: ok\n");
    }
    StringBuilder sql = new StringBuilder();
    for (int i = 0; contract.length() + sql.length() < 1_040_000; i++) {
      sql.append("create table t")
          .append(i)
          .append(" (\n  id uuid not null,\n  name varchar(120) not null default 'x',\n")
          .append("  quantity integer not null check (quantity >= 0),\n")
          .append("  constraint pk_t")
          .append(i)
          .append(" primary key (id)\n);\n");
    }
    McpSyncClient client = agent();
    Held held = claim(client);
    answer(client, "submit_spec", spec(held));
    // A wrong last statement, so that every call checks everything and stores nothing.
    Map<String, Object> design = new HashMap<>(design(held, 1, contract.toString()));
    design.put(
        "migrations",
        List.of(Map.of("name", "V1__big.sql", "sql", sql + "create tabel last (id int);")));
    // The first call warms the parser up; NFR-001 is a p95 of the calls of a running service.
    refusal(client, "submit_design", design);
    for (int i = 0; i < 5; i++) {
      long start = System.nanoTime();
      assertThat(refusal(client, "submit_design", design)).contains("db/migration/V1__big.sql:");
      assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
    }

    // Above the limit of a submission, below that of the request.
    design.put("openapi", contract + "#".repeat(600_000));
    assertThat(refusal(client, "submit_design", design)).contains("SUBMISSION_TOO_LARGE");
  }
}
