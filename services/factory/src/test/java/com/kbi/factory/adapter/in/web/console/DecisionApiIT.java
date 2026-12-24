package com.kbi.factory.adapter.in.web.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.command.StartRunCommand;
import com.kbi.factory.application.model.command.SubmitDesignCommand;
import com.kbi.factory.application.model.command.SubmitSpecCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.query.TaskQuery;
import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.model.result.SubmissionOutcome;
import com.kbi.factory.application.port.in.GetTaskUseCase;
import com.kbi.factory.application.port.in.PurgeExpiredChallengesUseCase;
import com.kbi.factory.application.port.in.RunDueJobsUseCase;
import com.kbi.factory.application.port.in.StartRunUseCase;
import com.kbi.factory.application.port.in.SubmitDesignUseCase;
import com.kbi.factory.application.port.in.SubmitSpecUseCase;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.support.Agent;
import com.kbi.factory.support.ApiTest;
import com.kbi.factory.support.MutableClock;
import com.kbi.factory.support.MutableClockConfig;
import com.kbi.factory.support.SoftwareAuthenticator;
import com.kbi.factory.support.Submissions;
import com.kbi.factory.support.TokenIssuer;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** The console's API: passkeys, the design review and the decisions on it (PRD-006). */
@TestPropertySource(
    properties = {
      "factory.features.mcp=true",
      "factory.features.design-stages=true",
      "factory.features.console=true",
      "factory.console.public-url=" + DecisionApiIT.ORIGIN,
      "factory.mcp.public-url=https://factory.test",
      "factory.identity.client-secret=test-secret",
      "factory.identity.token-uri=http://localhost:1/token",
      "factory.identity.admin-uri=http://localhost:1/admin"
    })
@Import(MutableClockConfig.class)
class DecisionApiIT extends ApiTest {

  static final String ORIGIN = "http://localhost:8080";

  private static final String CONSOLE = "factory-console";

  /** The contract with one more endpoint, which a later design removes. */
  private static final String WITH_DELETE =
      Submissions.CONTRACT.replace(
          "components:\n",
          """
              delete:
                operationId: deleteOrder
                parameters:
                  - name: id
                    in: path
                    required: true
                    schema: {type: string, format: uuid}
                responses:
                  "204":
                    description: Deleted.
          components:
          """);

  @Autowired private StartRunUseCase startRun;
  @Autowired private GetTaskUseCase tasks;
  @Autowired private SubmitSpecUseCase submitSpec;
  @Autowired private SubmitDesignUseCase submitDesign;
  @Autowired private RunDueJobsUseCase jobs;
  @Autowired private MutableClock clock;
  @Autowired private PurgeExpiredChallengesUseCase purge;
  @Autowired private MeterRegistry metrics;

  private final String admin = unique("admin");
  private final String developer = unique("dev");
  private final String second = unique("approver");

  /** A project with a developer who approves and a second approver. */
  private String project(boolean requiresSecondApprover) throws Exception {
    MvcResult created =
        postProject(
                issuer.token(admin),
                "{\"name\":\""
                    + unique("project")
                    + "\",\"requiresSecondApprover\":"
                    + requiresSecondApprover
                    + "}")
            .andExpect(status().isCreated())
            .andReturn();
    String id = body(created).get("id").asString();
    putMembers(
            issuer.token(admin),
            id,
            "{\"version\":0,\"members\":[{\"subject\":\""
                + admin
                + "\",\"roles\":[\"ADMINISTRATOR\"]},{\"subject\":\""
                + developer
                + "\",\"roles\":[\"DEVELOPER\",\"APPROVER\"]},{\"subject\":\""
                + second
                + "\",\"roles\":[\"APPROVER\"]}]}")
        .andExpect(status().isOk());
    submitInput(developer, id);
    return id;
  }

  private String start(String project) {
    Run run =
        startRun.start(
            new Caller(developer), new StartRunCommand(new ProjectId(UUID.fromString(project)), 1));
    return run.id().value().toString();
  }

  private AgentCaller agent(String project) {
    return Agent.of(new Caller(developer), new ProjectId(UUID.fromString(project)));
  }

  private AgentTask claim(String project, String run) {
    return tasks
        .getTask(agent(project), new TaskQuery(new RunId(UUID.fromString(run)), null))
        .orElseThrow();
  }

  private Map<String, Object> answeredSpec() {
    Map<String, Object> spec = new HashMap<>(Submissions.spec());
    spec.put("openQuestions", List.of(Map.of("question", "Who may cancel?", "answer", "Anyone.")));
    return spec;
  }

  private int submitSpec(String project, AgentTask task, Map<String, Object> spec) {
    SubmissionOutcome outcome =
        submitSpec.submitSpec(
            agent(project),
            new SubmitSpecCommand(
                task.run().id(),
                task.claim().claimId(),
                UUID.randomUUID(),
                json.writeValueAsString(spec)));
    return ((SubmissionOutcome.SpecStored) outcome).specVersion();
  }

  private void submitDesign(
      String project, String run, AgentTask task, int specVersion, String contract)
      throws Exception {
    SubmissionOutcome outcome =
        submitDesign.submitDesign(
            agent(project),
            new SubmitDesignCommand(
                task.run().id(),
                task.claim().claimId(),
                UUID.randomUUID(),
                specVersion,
                new DesignDocument(contract, Submissions.migrations())));
    assertThat(outcome).as(outcome.toString()).isInstanceOf(SubmissionOutcome.DesignStored.class);
    for (int i = 0; i < 20 && !"WAITING_FOR_APPROVAL".equals(state(project, run)); i++) {
      jobs.runDueJobs();
    }
    assertThat(state(project, run)).isEqualTo("WAITING_FOR_APPROVAL");
  }

  /** A run whose design waits for approval. */
  private String waiting(String project, Map<String, Object> spec, String contract)
      throws Exception {
    String run = start(project);
    AgentTask task = claim(project, run);
    submitDesign(project, run, task, submitSpec(project, task, spec), contract);
    return run;
  }

  private String waiting(String project) throws Exception {
    return waiting(project, answeredSpec(), Submissions.CONTRACT);
  }

  private String state(String project, String run) throws Exception {
    MvcResult result =
        perform(get("/v1/projects/{p}/runs/{r}", project, run), issuer.token(developer))
            .andExpect(status().isOk())
            .andReturn();
    return body(result).get("state").asString();
  }

  /** A token of the console, of a person who signed in the given time ago. */
  private String console(String subject, Duration signedInAgo) {
    return issuer.sign(
        TokenIssuer.claims(subject)
            .claim("azp", CONSOLE)
            .claim("auth_time", Date.from(clock.instant().minus(signedInAgo)))
            .build());
  }

  private String console(String subject) {
    return console(subject, Duration.ZERO);
  }

  private ResultActions postJson(String token, String body, String path, Object... ids)
      throws Exception {
    return perform(post(path, ids).contentType(MediaType.APPLICATION_JSON).content(body), token);
  }

  /** Registers a new passkey of the person and returns its authenticator. */
  private SoftwareAuthenticator passkey(String subject) throws Exception {
    SoftwareAuthenticator authenticator = new SoftwareAuthenticator(ORIGIN);
    register(subject, authenticator).andExpect(status().isCreated());
    return authenticator;
  }

  private ResultActions register(String subject, SoftwareAuthenticator authenticator)
      throws Exception {
    String token = console(subject);
    MvcResult options =
        perform(post("/v1/passkeys/challenges"), token).andExpect(status().isOk()).andReturn();
    Map<String, Object> request =
        new LinkedHashMap<>(authenticator.register(body(options).get("challenge").asString()));
    request.put("challengeId", body(options).get("challengeId").asString());
    request.put("name", "laptop");
    conforming(body(options), "PasskeyOptions");
    conforming(json.valueToTree(request), "RegisterPasskey");
    return postJson(token, json.writeValueAsString(request), "/v1/passkeys");
  }

  private JsonNode review(String subject, String project, String run) throws Exception {
    return conforming(
        body(
            perform(get("/v1/projects/{p}/runs/{r}/review", project, run), console(subject))
                .andExpect(status().isOk())
                .andReturn()),
        "Review");
  }

  private String digest(String project, String run) throws Exception {
    return review(developer, project, run).get("design").get("digest").asString();
  }

  private ResultActions challenge(
      String subject, String project, String run, String decision, String digest) throws Exception {
    return postJson(
        console(subject),
        "{\"decision\":\"" + decision + "\",\"digest\":\"" + digest + "\"}",
        "/v1/projects/{p}/runs/{r}/decision-challenges",
        project,
        run);
  }

  /** The body of a decision, signed now over a new challenge. */
  private Map<String, Object> signed(
      String subject,
      SoftwareAuthenticator authenticator,
      String project,
      String run,
      String decision,
      String digest)
      throws Exception {
    JsonNode options =
        conforming(
            body(
                challenge(subject, project, run, decision, digest)
                    .andExpect(status().isOk())
                    .andReturn()),
            "DecisionOptions");
    Map<String, Object> request = new LinkedHashMap<>();
    request.put("digest", digest);
    request.put("challengeId", options.get("challengeId").asString());
    request.put("assertion", authenticator.sign(options.get("challenge").asString()));
    return request;
  }

  private ResultActions approve(
      String subject, String project, String run, Map<String, Object> request) throws Exception {
    return postJson(
        console(subject),
        json.writeValueAsString(request),
        "/v1/projects/{p}/runs/{r}/approval",
        project,
        run);
  }

  private ResultActions approve(
      String subject, SoftwareAuthenticator authenticator, String project, String run)
      throws Exception {
    return approve(
        subject,
        project,
        run,
        signed(subject, authenticator, project, run, "APPROVE", digest(project, run)));
  }

  private void reject(SoftwareAuthenticator authenticator, String project, String run, String why)
      throws Exception {
    Map<String, Object> request =
        signed(developer, authenticator, project, run, "REJECT", digest(project, run));
    request.put("reason", why);
    postJson(
            console(developer),
            json.writeValueAsString(request),
            "/v1/projects/{p}/runs/{r}/rejection",
            project,
            run)
        .andExpect(status().isOk());
  }

  private double counted(String name) {
    var counter = metrics.find(name).counter();
    return counter == null ? 0 : counter.count();
  }

  /**
   * Checks a response body against its schema in api/openapi.yaml. The API tests' contract
   * validator needs another version of the schema library than these tests run with.
   */
  private JsonNode conforming(JsonNode body, String schema) throws Exception {
    JsonNode contract =
        YAMLMapper.builder().build().readTree(Files.readString(Path.of("api/openapi.yaml")));
    ObjectNode document = json.createObjectNode().put("$ref", "#/components/schemas/" + schema);
    document.set("components", contract.get("components"));
    assertThat(
            SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                .getSchema(document)
                .validate(body))
        .isEmpty();
    return body;
  }

  private long decisions(String run) {
    return database.count("select count(*) from run_decision where run_id = ?::uuid", run);
  }

  /** PRD-006 AC-009. */
  @Test
  void approvesTheRunOfThePersonWhoStartedItWithTheirPasskey() throws Exception {
    final double granted = counted("kbi.factory.approvals.granted");
    String project = project(false);
    SoftwareAuthenticator authenticator = passkey(developer);
    String run = waiting(project);

    JsonNode review = review(developer, project, run);
    assertThat(review.get("design").get("spec").get("rules").toString()).contains("BR-001");
    assertThat(review.get("design").get("contract").asString()).contains("getOrder");
    assertThat(review.get("design").get("migrations").get(0).get("sql").asString())
        .contains("customer_order");
    assertThat(review.get("requiredApprovals").asInt()).isEqualTo(1);

    Map<String, Object> request =
        signed(developer, authenticator, project, run, "APPROVE", digest(project, run));
    MvcResult approved =
        approve(developer, project, run, request)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.approvals").value(1))
            .andExpect(jsonPath("$.run.state").value("FACTORY_RUNNING"))
            .andReturn();
    conforming(body(approved), "Decision");
    conforming(json.valueToTree(request), "Approval");
    conforming(
        body(
            challenge(developer, project, run, "REJECT", "0".repeat(64))
                .andExpect(status().isConflict())
                .andReturn()),
        "Problem");
    jobs.runDueJobs();

    assertThat(state(project, run)).isEqualTo("COMPLETED");
    assertThat(decisions(run)).isEqualTo(1);
    assertThat(counted("kbi.factory.approvals.granted")).isEqualTo(granted + 1);
    assertThat(
            database.count(
                "select count(*) from audit_event where project_id = ?::uuid and action_name ="
                    + " 'RUN_APPROVED'",
                project))
        .isEqualTo(1);
  }

  /** PRD-006 AC-005. */
  @Test
  void needsTwoDifferentPeopleWhenSecondApprovalIsRequired() throws Exception {
    String project = project(true);
    SoftwareAuthenticator first = passkey(developer);
    SoftwareAuthenticator other = passkey(second);
    String run = waiting(project);

    approve(developer, first, project, run)
        .andExpect(jsonPath("$.approvals").value(1))
        .andExpect(jsonPath("$.requiredApprovals").value(2))
        .andExpect(jsonPath("$.run.state").value("WAITING_FOR_APPROVAL"));
    approve(developer, first, project, run)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.approvals").value(1));
    assertThat(review(second, project, run).get("approvals").size()).isEqualTo(1);
    assertThat(decisions(run)).isEqualTo(1);

    approve(second, other, project, run)
        .andExpect(jsonPath("$.approvals").value(2))
        .andExpect(jsonPath("$.run.state").value("FACTORY_RUNNING"));
  }

  /** PRD-006 AC-003. */
  @Test
  void refusesAnOldReplayedOrDifferentConfirmation() throws Exception {
    String project = project(true);
    SoftwareAuthenticator authenticator = passkey(developer);
    String run = waiting(project);
    String digest = digest(project, run);

    Map<String, Object> old = signed(developer, authenticator, project, run, "APPROVE", digest);
    clock.advance(Duration.ofMinutes(6));
    approve(developer, project, run, old)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("PASSKEY_REFUSED"));

    Map<String, Object> rejection =
        signed(developer, authenticator, project, run, "REJECT", digest);
    approve(developer, project, run, rejection).andExpect(status().isForbidden());

    Map<String, Object> foreign = signed(developer, authenticator, project, run, "APPROVE", digest);
    approve(second, project, run, foreign).andExpect(status().isForbidden());

    Map<String, Object> used = signed(developer, authenticator, project, run, "APPROVE", digest);
    approve(developer, project, run, used).andExpect(status().isOk());
    approve(developer, project, run, used).andExpect(status().isForbidden());

    assertThat(decisions(run)).isEqualTo(1);
    assertThat(state(project, run)).isEqualTo("WAITING_FOR_APPROVAL");
  }

  /** PRD-006 AC-003. */
  @Test
  void refusesSignaturesThatDoNotProveThePersonOnTheConsole() throws Exception {
    String project = project(false);
    SoftwareAuthenticator authenticator = passkey(developer);
    String run = waiting(project);
    final String digest = digest(project, run);

    authenticator.verifiesUser = false;
    approve(developer, authenticator, project, run).andExpect(status().isForbidden());
    authenticator.verifiesUser = true;
    authenticator.origin = "https://attacker.test";
    approve(developer, authenticator, project, run).andExpect(status().isForbidden());
    authenticator.origin = ORIGIN;
    authenticator.relyingPartyId = "attacker.test";
    approve(developer, authenticator, project, run).andExpect(status().isForbidden());
    authenticator.relyingPartyId = "localhost";

    Map<String, Object> request = signed(developer, authenticator, project, run, "APPROVE", digest);
    request.put("assertion", authenticator.sign("c29tZXRoaW5nLWVsc2U"));
    approve(developer, project, run, request).andExpect(status().isForbidden());

    SoftwareAuthenticator unknown = new SoftwareAuthenticator(ORIGIN);
    approve(developer, unknown, project, run).andExpect(status().isForbidden());
    assertThat(decisions(run)).isZero();
  }

  /** PRD-006 AC-003. */
  @Test
  void takesDecisionsOnlyFromTheConsole() throws Exception {
    String project = project(false);
    String run = waiting(project);
    String digest = digest(project, run);
    String body = "{\"decision\":\"APPROVE\",\"digest\":\"" + digest + "\"}";
    String path = "/v1/projects/{p}/runs/{r}/decision-challenges";
    String agentToken = issuer.sign(TokenIssuer.claims(developer).audience("factory-mcp").build());
    String commandLine =
        issuer.sign(TokenIssuer.claims(developer).claim("azp", "factory-cli").build());

    postJson(agentToken, body, path, project, run).andExpect(status().isUnauthorized());
    postJson(commandLine, body, path, project, run).andExpect(status().isForbidden());
    postJson(issuer.token(developer), body, path, project, run).andExpect(status().isForbidden());
    postJson(console(admin), body, path, project, run).andExpect(status().isForbidden());
  }

  /** PRD-006 AC-004. */
  @Test
  void refusesDigestsOfReplacedDesigns() throws Exception {
    String project = project(false);
    SoftwareAuthenticator authenticator = passkey(developer);
    String run = waiting(project);
    String replaced = digest(project, run);
    reject(authenticator, project, run, "Say what is deleted.");
    submitDesign(project, run, claim(project, run), 1, WITH_DELETE);

    challenge(developer, project, run, "APPROVE", replaced)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CONTENT_CHANGED"));
    assertThat(digest(project, run)).isNotEqualTo(replaced);
  }

  /** PRD-006 AC-002, AC-006. */
  @Test
  void showsTheAgentTheReasonAndTheReviewerWhatTheNewDesignBreaks() throws Exception {
    final double rejected = counted("kbi.factory.approvals.rejected");
    String project = project(false);
    SoftwareAuthenticator authenticator = passkey(developer);
    String run = waiting(project, answeredSpec(), WITH_DELETE);
    JsonNode first = review(developer, project, run);
    // What there is no value for is left out, as the contract says.
    assertThat(first.has("lastReviewed")).isFalse();
    assertThat(first.has("approved")).isFalse();

    reject(authenticator, project, run, "Do not delete orders.");
    assertThat(counted("kbi.factory.approvals.rejected")).isEqualTo(rejected + 1);
    AgentTask task = claim(project, run);
    assertThat(task.rejection()).isEqualTo("Do not delete orders.");
    submitDesign(project, run, task, 1, Submissions.CONTRACT);

    JsonNode review = review(developer, project, run);
    assertThat(review.get("design").get("version").asInt()).isEqualTo(2);
    JsonNode last = review.get("lastReviewed");
    assertThat(last.get("design").get("contract").asString()).contains("deleteOrder");
    assertThat(last.get("breakingChanges").toString())
        .contains("DELETE /v1/orders/{id}", "removed");
  }

  @Test
  void comparesWithTheDesignApprovedBefore() throws Exception {
    String project = project(false);
    SoftwareAuthenticator authenticator = passkey(developer);
    String first = waiting(project, answeredSpec(), WITH_DELETE);
    approve(developer, authenticator, project, first).andExpect(status().isOk());
    jobs.runDueJobs();

    String next = waiting(project);
    JsonNode approved = review(second, project, next).get("approved");
    assertThat(approved.get("design").get("contract").asString()).contains("deleteOrder");
    assertThat(approved.get("breakingChanges").size()).isPositive();
  }

  /** PRD-006 AC-007. */
  @Test
  void approvesNothingWhileQuestionsAreOpen() throws Exception {
    String project = project(false);
    SoftwareAuthenticator authenticator = passkey(developer);
    String run = waiting(project, Submissions.spec(), Submissions.CONTRACT);
    JsonNode review = review(developer, project, run);
    assertThat(review.get("unansweredQuestions").toString()).contains(Submissions.UNANSWERED);

    challenge(developer, project, run, "APPROVE", digest(project, run))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("UNANSWERED_QUESTIONS"));
    reject(authenticator, project, run, "Orders are in euro.");
    assertThat(claim(project, run).rejection()).contains("euro");
  }

  /** PRD-006 AC-008. */
  @Test
  void addsAndRemovesPasskeysOnlyRightAfterSigningIn() throws Exception {
    String stale = console(developer, Duration.ofMinutes(6));
    perform(post("/v1/passkeys/challenges"), stale)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("REAUTHENTICATION_REQUIRED"));
    String withoutTime = issuer.sign(TokenIssuer.claims(developer).claim("azp", CONSOLE).build());
    perform(post("/v1/passkeys/challenges"), withoutTime).andExpect(status().isForbidden());
    perform(post("/v1/passkeys/challenges"), issuer.token(developer))
        .andExpect(status().isForbidden());
    perform(
            post("/v1/passkeys/challenges"),
            issuer.sign(TokenIssuer.claims(developer).audience("factory-mcp").build()))
        .andExpect(status().isUnauthorized());

    passkey(developer);
    JsonNode page =
        conforming(
            body(
                perform(get("/v1/passkeys"), console(developer))
                    .andExpect(status().isOk())
                    .andReturn()),
            "PasskeyPage");
    String id = page.get("items").get(0).get("id").asString();
    perform(delete("/v1/passkeys/{id}", id), stale).andExpect(status().isForbidden());
    perform(delete("/v1/passkeys/{id}", id), console(second)).andExpect(status().isNotFound());
    perform(delete("/v1/passkeys/{id}", id), console(developer)).andExpect(status().isNoContent());
    perform(get("/v1/passkeys"), console(developer)).andExpect(jsonPath("$.items").isEmpty());
  }

  @Test
  void approvesNothingWithRemovedPasskeys() throws Exception {
    String project = project(false);
    SoftwareAuthenticator authenticator = passkey(developer);
    String run = waiting(project);
    JsonNode page =
        body(perform(get("/v1/passkeys"), console(developer)).andReturn()).get("items").get(0);
    perform(delete("/v1/passkeys/{id}", page.get("id").asString()), console(developer))
        .andExpect(status().isNoContent());

    approve(developer, authenticator, project, run).andExpect(status().isForbidden());
  }

  @Test
  void keepsAtMostTenPasskeysOfOnePersonAndPagesThem() throws Exception {
    for (int i = 0; i < 10; i++) {
      passkey(developer);
    }
    register(developer, new SoftwareAuthenticator(ORIGIN))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PASSKEY_NOT_ADDED"));

    JsonNode first = body(perform(get("/v1/passkeys?limit=6"), console(developer)).andReturn());
    assertThat(first.get("items").size()).isEqualTo(6);
    JsonNode rest =
        body(
            perform(
                    get("/v1/passkeys?limit=6&cursor={c}", first.get("nextCursor").asString()),
                    console(developer))
                .andReturn());
    assertThat(rest.get("items").size()).isEqualTo(4);
  }

  @Test
  void forgetsChallengesThatExpiredUnused() throws Exception {
    perform(post("/v1/passkeys/challenges"), console(developer)).andExpect(status().isOk());

    clock.advance(Duration.ofMinutes(4));
    purge.purgeChallenges();
    assertThat(challenges(developer)).isEqualTo(1);
    clock.advance(Duration.ofMinutes(2));
    purge.purgeChallenges();
    assertThat(challenges(developer)).isZero();
  }

  private long challenges(String subject) {
    return database.count(
        "select count(*) from passkey_challenge where holder_subject = ?", subject);
  }

  /** PRD-006 AC-001. */
  @Test
  void letsTheConsoleSubmitAnInputSeeTheRunAndStopIt() throws Exception {
    String project = project(false);
    String token = console(developer);
    postJson(token, "{\"inputVersion\":1}", "/v1/projects/{p}/runs", project)
        .andExpect(status().isCreated());
    JsonNode runs =
        body(perform(get("/v1/projects/{p}/runs", project), token).andReturn()).get("items");
    String run = runs.get(0).get("id").asString();
    perform(post("/v1/projects/{p}/runs/{r}/stop", project, run), token)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("STOPPED"));
  }

  @Test
  void tellsTheConsoleWhereToSignInUnderStrictPolicy() throws Exception {
    mvc.perform(get("/console/config.json"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.issuer").value(TokenIssuer.ISSUER))
        .andExpect(jsonPath("$.clientId").value(CONSOLE))
        .andExpect(
            header()
                .string(
                    "Content-Security-Policy",
                    "default-src 'self'; connect-src 'self' https://sso.test; object-src 'none';"
                        + " base-uri 'none'; form-action 'self'; frame-ancestors 'none'"));
  }
}
