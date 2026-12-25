package com.kbi.factory.adapter.in.web.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.model.result.MailMessage;
import com.kbi.factory.application.port.in.DeliverMailUseCase;
import com.kbi.factory.application.port.in.SendRemindersUseCase;
import com.kbi.factory.application.port.out.ReminderStore;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Reminder;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.domain.model.SourceFile;
import com.kbi.factory.support.SmtpStandIn;
import com.kbi.factory.support.SoftwareAuthenticator;
import com.kbi.factory.support.Submissions;
import com.kbi.factory.support.TokenIssuer;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/** Code approval, paused runs, cleared alarms and reminders (PRD-011). */
@TestPropertySource(
    properties = {
      "factory.features.review=true",
      "factory.features.code-approval=true",
      // The tests run the reminder work themselves.
      "factory.reminders.check-interval=1h",
      "factory.reminders.mail-interval=1h"
    })
class CodeApprovalIT extends SandboxApiTest {

  private static final String REVIEW = "/v1/projects/{p}/runs/{r}/code-review";
  private static final String TEST = "src/test/java/app/domain/OrderTest.java";
  private static final String TESTS =
      """
      class OrderTest {
        @Test
        @Tag("%s")
        void rejectsZero() {}
      }
      """
          .formatted("BR-001");

  @Autowired private SendRemindersUseCase reminders;
  @Autowired private DeliverMailUseCase mails;
  @Autowired private ReminderStore reminderStore;
  @Autowired private PlatformTransactionManager transactions;

  private final SmtpStandIn mailServer = SmtpStandIn.shared();
  private final SoftwareAuthenticator authenticator = new SoftwareAuthenticator(ORIGIN);

  @DynamicPropertySource
  static void mailServer(DynamicPropertyRegistry registry) {
    registry.add("spring.mail.host", () -> "127.0.0.1");
    registry.add("spring.mail.port", () -> SmtpStandIn.shared().port());
  }

  @AfterEach
  void repairMailServer() {
    mailServer.down(false);
  }

  /** AC-001: what was reviewed is what is approved. */
  @Test
  void approvesExactlyTheReviewedVersion() throws Exception {
    submit(built(), 0, code("record Order() {}"));
    passed(List.of());
    until("WAITING_FOR_APPROVAL");
    final String first = review().get("treeDigest").asString();
    final Map<String, Object> early = decision("APPROVE", first);
    reject("Use a long.", false).andExpect(status().isOk());

    submit(claim(project, run), 1, code("record Order(long quantity) {}"));
    passed(List.of());
    until("WAITING_FOR_APPROVAL");
    approve(developer, project, run, early).andExpect(status().is4xxClientError());
    challenge(developer, project, run, "APPROVE", first)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CONTENT_CHANGED"));

    approve(developer, project, run, decision("APPROVE", review().get("treeDigest").asString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.approvals").value(1));
    until("COMPLETED");
    conforming(review(), "CodeReview");
  }

  /** AC-002: "the design is wrong" pauses the run, and redoing it returns to the first step. */
  @Test
  void pausesForWrongDesignAndRedoesIt() throws Exception {
    final double paused = counted("kbi.factory.runs.paused");
    submit(built(), 0, code("record Order() {}"));
    passed(List.of());
    until("WAITING_FOR_APPROVAL");
    assertThat(review(developer, project, run).get("decidable").asBoolean()).isFalse();

    reject("Orders need lines.", true).andExpect(status().isOk());
    assertThat(state(project, run)).isEqualTo("PAUSED");
    assertThat(counted("kbi.factory.runs.paused")).isEqualTo(paused + 1);

    act("design-redo").andExpect(status().isOk());
    assertThat(state(project, run)).isEqualTo("WAITING_FOR_AGENT");
    act("design-redo").andExpect(status().isConflict());
    assertThat(database.count("select count(*) from run_scaffold where run_id = ?::uuid", run))
        .isZero();
    assertThat(database.count("select count(*) from code_version where run_id = ?::uuid", run))
        .isEqualTo(1);
    AgentTask redo = claim(project, run);
    assertThat(redo.codeVersion()).isNull();
    assertThat(redo.rejection()).isEqualTo("Orders need lines.");

    submitDesign(
        project, run, redo, submitSpec(project, redo, answeredSpec()), Submissions.CONTRACT);
    assertThat(review(developer, project, run).get("decidable").asBoolean()).isTrue();
    approve(developer, authenticator, project, run).andExpect(status().isOk());
    until("WAITING_FOR_AGENT");
    // Version numbers go on; the files of the withdrawn design's version are gone.
    AgentTask code = claim(project, run);
    assertThat(code.codeVersion()).isEqualTo(1);
    assertThat(code.files()).doesNotContain(TEST);
  }

  /** FR-004: a resumed run repeats the step that gave up, with new retries. */
  @Test
  void resumesTheRunThatOutagesPaused() throws Exception {
    submit(built(), 0, code("record Order() {}"));
    for (int outage = 1; outage <= 3; outage++) {
      report(claimed(), "OUTAGE", List.of(), List.of());
    }
    until("PAUSED");

    perform(post("/v1/projects/{p}/runs/{r}/resume", project, run), issuer.token(developer))
        .andExpect(status().isForbidden());
    act("resume").andExpect(status().isOk());
    act("resume").andExpect(status().isConflict());
    // One more outage does not pause the resumed run at once.
    report(claimed(), "OUTAGE", List.of(), List.of());
    passed(List.of());
    until("WAITING_FOR_APPROVAL");
  }

  /** AC-003: a cleared alarm lets the version through and stays listed with person and reason. */
  @Test
  void listsTheClearedAlarmWithPersonAndReason() throws Exception {
    final double cleared = counted("kbi.factory.alarms.cleared");
    submit(built(), 0, code("record Order() {}"));
    passed(List.of(finding()));
    until("WAITING_FOR_AGENT");
    String alarm = review().get("findings").get(0).get("id").asString();

    clear("unknown", "No such alarm.").andExpect(status().isNotFound());
    clear(alarm, "The host is a constant.").andExpect(status().isOk());

    assertThat(state(project, run)).isEqualTo("WAITING_FOR_APPROVAL");
    JsonNode review = conforming(review(), "CodeReview");
    assertThat(review.get("blocking").asBoolean()).isFalse();
    assertThat(review.get("findings").get(0).get("cleared").asBoolean()).isTrue();
    JsonNode listed = review.get("clearedAlarms").get(0);
    assertThat(listed.get("clearedBy").asString()).isEqualTo(developer);
    assertThat(listed.get("reason").asString()).isEqualTo("The host is a constant.");
    assertThat(counted("kbi.factory.alarms.cleared")).isEqualTo(cleared + 1);
    assertThat(
            database.count(
                "select count(*) from audit_event where project_id = ?::uuid"
                    + " and action_name = 'RUN_ALARM_CLEARED'",
                project))
        .isEqualTo(1);
    approve(developer, project, run, decision("APPROVE", review.get("treeDigest").asString()))
        .andExpect(status().isOk());
    until("COMPLETED");
  }

  /** AC-004 and AC-005: a day of waiting brings a reminder, even when mail was down. */
  @Test
  void remindsInTheConsoleAndByMailOnceTheServerIsBack() throws Exception {
    final String address = developer + "@example.test";
    submit(built(), 0, code("record Order() {}"));
    passed(List.of());
    until("WAITING_FOR_APPROVAL");
    perform(get("/v1/reminders"), signedIn(address))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isEmpty());
    mailServer.down(true);

    clock.advance(Duration.ofHours(23).plusMinutes(1));
    reminders.remind();
    mails.deliver();

    assertThat(state(project, run)).isEqualTo("WAITING_FOR_APPROVAL");
    assertThat(sentTo(address)).isEmpty();
    JsonNode listed =
        conforming(body(perform(get("/v1/reminders"), signedIn(address)).andReturn()), "Reminders")
            .get("items");
    assertThat(listed).hasSize(1);
    assertThat(listed.get(0).get("runId").asString()).isEqualTo(run);

    mailServer.down(false);
    clock.advance(Duration.ofMinutes(5));
    mails.deliver();
    assertThat(sentTo(address)).singleElement().asString().contains("/console/#/projects/");

    reminders.remind();
    mails.deliver();
    assertThat(sentTo(address)).hasSize(1);

    clock.advance(Duration.ofHours(24));
    reminders.remind();
    mails.deliver();
    assertThat(sentTo(address)).hasSize(2);
  }

  /** FR-007: a reminder and its mails are written together or not at all. */
  @Test
  void writesReminderAndMailsInOneTransaction() throws Exception {
    project = project(false);
    run = waiting(project);
    Reminder reminder =
        new Reminder(
            UUID.randomUUID(),
            new ProjectId(UUID.fromString(project)),
            new RunId(UUID.fromString(run)),
            1,
            99,
            RunState.WAITING_FOR_APPROVAL,
            1,
            Instant.now(),
            Instant.now());
    String subject = unique("mail");
    MailMessage message = new MailMessage(subject + "@example.test", subject, "text");
    String outbox = "select count(*) from mail_outbox where subject = ?";

    assertThatIllegalStateException()
        .isThrownBy(() ->
            new TransactionTemplate(transactions)
                .executeWithoutResult(status -> {
                  reminderStore.add(reminder, List.of(message));
                  throw new IllegalStateException("The work around it failed");
                }));
    assertThat(database.count(outbox, subject)).isZero();
    assertThat(remindersOfTheRun()).isZero();

    assertThat(reminderStore.add(reminder, List.of(message))).isTrue();
    assertThat(reminderStore.add(reminder, List.of(message))).isFalse();
    assertThat(database.count(outbox, subject)).isEqualTo(1);
    assertThat(remindersOfTheRun()).isEqualTo(1);
  }

  private long remindersOfTheRun() {
    return database.count("select count(*) from run_reminder where run_id = ?::uuid", run);
  }

  private AgentTask built() throws Exception {
    AgentTask task = held();
    // The design approval of the held run used a passkey of the developer; code needs one too.
    register(developer, authenticator).andExpect(status().isCreated());
    return task;
  }

  private static CodeChange code(String order) {
    return new CodeChange(
        List.of(new SourceFile(ORDER, order), new SourceFile(TEST, TESTS)), List.of(), null);
  }

  private static Map<String, Object> finding() {
    return Map.of(
        "kind",
        "SECURITY",
        "rule",
        "kbi.open-redirect",
        "severity",
        "HIGH",
        "path",
        ORDER,
        "line",
        1,
        "message",
        "m");
  }

  private void passed(List<Map<String, Object>> findings) throws Exception {
    send(
        claimed(),
        Map.of(
            "outcome",
            "PASSED",
            "errors",
            List.of(),
            "missingLibraries",
            List.of(),
            "log",
            "log",
            "review",
            Map.of(
                "findings",
                findings,
                "rules",
                List.of(Map.of("rule", "BR-001", "covered", 2, "detected", 2)))));
  }

  private JsonNode review() throws Exception {
    return body(
        perform(get(REVIEW, project, run), issuer.token(developer))
            .andExpect(status().isOk())
            .andReturn());
  }

  private Map<String, Object> decision(String decision, String digest) throws Exception {
    return signed(developer, authenticator, project, run, decision, digest);
  }

  private ResultActions reject(String reason, boolean designWrong) throws Exception {
    Map<String, Object> request =
        new LinkedHashMap<>(decision("REJECT", review().get("treeDigest").asString()));
    request.put("reason", reason);
    request.put("designWrong", designWrong);
    return postJson(
        console(developer),
        json.writeValueAsString(request),
        "/v1/projects/{p}/runs/{r}/rejection",
        project,
        run);
  }

  private ResultActions act(String action) throws Exception {
    return perform(post("/v1/projects/{p}/runs/{r}/" + action, project, run), console(developer));
  }

  private ResultActions clear(String alarm, String reason) throws Exception {
    return postJson(
        console(developer),
        json.writeValueAsString(Map.of("alarmId", alarm, "reason", reason)),
        "/v1/projects/{p}/runs/{r}/cleared-alarms",
        project,
        run);
  }

  /** A token whose verified address the factory keeps for reminders. */
  private String signedIn(String address) {
    return issuer.sign(
        TokenIssuer.claims(developer)
            .claim("azp", CONSOLE)
            .claim("auth_time", Date.from(clock.instant()))
            .claim("email", address)
            .claim("email_verified", true)
            .build());
  }

  private List<String> sentTo(String address) {
    return mailServer.mails().stream().filter(mail -> mail.contains("To: " + address)).toList();
  }
}
