package com.kbi.factory.adapter.in.web.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** A project, a run that waits for approval and the console's calls on it. */
@Import(MutableClockConfig.class)
abstract class ConsoleApiTest extends ApiTest {

  static final String ORIGIN = "http://localhost:8080";

  protected static final String CONSOLE = "factory-console";

  @Autowired protected StartRunUseCase startRun;
  @Autowired protected GetTaskUseCase tasks;
  @Autowired protected SubmitSpecUseCase submitSpec;
  @Autowired protected SubmitDesignUseCase submitDesign;
  @Autowired protected RunDueJobsUseCase jobs;
  @Autowired protected MutableClock clock;
  @Autowired protected PurgeExpiredChallengesUseCase purge;
  @Autowired protected MeterRegistry metrics;

  protected final String admin = unique("admin");
  protected final String developer = unique("dev");
  protected final String second = unique("approver");

  /** A project with a developer who approves and a second approver. */
  protected String project(boolean requiresSecondApprover) throws Exception {
    return project(unique("project"), requiresSecondApprover);
  }

  /** A project with this name, set up as the other one. */
  protected String project(String name, boolean requiresSecondApprover) throws Exception {
    MvcResult created =
        postProject(
                issuer.token(admin),
                "{\"name\":\""
                    + name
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

  protected String start(String project) {
    Run run =
        startRun.start(
            new Caller(developer), new StartRunCommand(new ProjectId(UUID.fromString(project)), 1));
    return run.id().value().toString();
  }

  protected AgentCaller agent(String project) {
    return Agent.of(new Caller(developer), new ProjectId(UUID.fromString(project)));
  }

  protected AgentTask claim(String project, String run) {
    return tasks
        .getTask(agent(project), new TaskQuery(new RunId(UUID.fromString(run)), null))
        .orElseThrow();
  }

  protected Map<String, Object> answeredSpec() {
    Map<String, Object> spec = new HashMap<>(Submissions.spec());
    spec.put("openQuestions", List.of(Map.of("question", "Who may cancel?", "answer", "Anyone.")));
    return spec;
  }

  protected int submitSpec(String project, AgentTask task, Map<String, Object> spec) {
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

  protected void submitDesign(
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
  protected String waiting(String project, Map<String, Object> spec, String contract)
      throws Exception {
    String run = start(project);
    AgentTask task = claim(project, run);
    submitDesign(project, run, task, submitSpec(project, task, spec), contract);
    return run;
  }

  protected String waiting(String project) throws Exception {
    return waiting(project, answeredSpec(), Submissions.CONTRACT);
  }

  protected String state(String project, String run) throws Exception {
    MvcResult result =
        perform(get("/v1/projects/{p}/runs/{r}", project, run), issuer.token(developer))
            .andExpect(status().isOk())
            .andReturn();
    return body(result).get("state").asString();
  }

  /** A token of the console, of a person who signed in the given time ago. */
  protected String console(String subject, Duration signedInAgo) {
    return issuer.sign(
        TokenIssuer.claims(subject)
            .claim("azp", CONSOLE)
            .claim("auth_time", Date.from(clock.instant().minus(signedInAgo)))
            .build());
  }

  protected String console(String subject) {
    return console(subject, Duration.ZERO);
  }

  protected ResultActions postJson(String token, String body, String path, Object... ids)
      throws Exception {
    return perform(post(path, ids).contentType(MediaType.APPLICATION_JSON).content(body), token);
  }

  /** Registers a new passkey of the person and returns its authenticator. */
  protected SoftwareAuthenticator passkey(String subject) throws Exception {
    SoftwareAuthenticator authenticator = new SoftwareAuthenticator(ORIGIN);
    register(subject, authenticator).andExpect(status().isCreated());
    return authenticator;
  }

  protected ResultActions register(String subject, SoftwareAuthenticator authenticator)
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

  protected JsonNode review(String subject, String project, String run) throws Exception {
    return conforming(
        body(
            perform(get("/v1/projects/{p}/runs/{r}/review", project, run), console(subject))
                .andExpect(status().isOk())
                .andReturn()),
        "Review");
  }

  protected String digest(String project, String run) throws Exception {
    return review(developer, project, run).get("design").get("digest").asString();
  }

  protected ResultActions challenge(
      String subject, String project, String run, String decision, String digest) throws Exception {
    return postJson(
        console(subject),
        "{\"decision\":\"" + decision + "\",\"digest\":\"" + digest + "\"}",
        "/v1/projects/{p}/runs/{r}/decision-challenges",
        project,
        run);
  }

  /** The body of a decision, signed now over a new challenge. */
  protected Map<String, Object> signed(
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

  protected ResultActions approve(
      String subject, String project, String run, Map<String, Object> request) throws Exception {
    return postJson(
        console(subject),
        json.writeValueAsString(request),
        "/v1/projects/{p}/runs/{r}/approval",
        project,
        run);
  }

  protected ResultActions approve(
      String subject, SoftwareAuthenticator authenticator, String project, String run)
      throws Exception {
    return approve(
        subject,
        project,
        run,
        signed(subject, authenticator, project, run, "APPROVE", digest(project, run)));
  }

  protected void reject(SoftwareAuthenticator authenticator, String project, String run, String why)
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

  /**
   * Checks a response body against its schema in api/openapi.yaml. The API tests' contract
   * validator needs another version of the schema library than these tests run with.
   */
  protected JsonNode conforming(JsonNode body, String schema) throws Exception {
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

  protected double counted(String name) {
    var counter = metrics.find(name).counter();
    return counter == null ? 0 : counter.count();
  }
}
