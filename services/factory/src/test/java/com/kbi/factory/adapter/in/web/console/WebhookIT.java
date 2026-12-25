package com.kbi.factory.adapter.in.web.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.adapter.in.cli.FactoryCli;
import com.kbi.factory.application.port.in.CheckPublicationsUseCase;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

/** Following published runs: webhooks, CI results and the command line (PRD-013). */
@TestPropertySource(
    properties = {
      "factory.features.review=true",
      "factory.features.code-approval=true",
      "factory.features.publish=true",
      "factory.features.webhooks=true",
      "factory.publish.app-id=12345",
      "factory.publish.repositories=published-hooks-merge=acme/hooks-merge,"
          + "published-hooks-dropped=acme/hooks-dropped,"
          + "published-hooks-checks=acme/hooks-checks,"
          + "published-hooks-other=acme/hooks-other,"
          + "published-hooks-manual=acme/hooks-manual,"
          + "published-hooks-cli=acme/hooks-cli",
      "factory.runs.retry-delay=100ms",
      // The tests look at the pull requests and run the reminder work themselves.
      "factory.webhooks.check-interval=1h",
      "factory.reminders.check-interval=1h",
      "factory.reminders.mail-interval=1h"
    })
class WebhookIT extends PublishedRunApiTest {

  private static final String SECRET = UUID.randomUUID().toString();
  private static final String RERUN = "/actions/runs/77/rerun-failed-jobs";

  @Autowired private CheckPublicationsUseCase checks;

  @DynamicPropertySource
  static void webhooks(DynamicPropertyRegistry registry) {
    registry.add("factory.webhooks.secret", () -> SECRET);
  }

  /** AC-001 and AC-003: a forged webhook changes nothing; a merge completes the run once. */
  @Test
  void completesTheRunForMergedPullRequestOnce() throws Exception {
    final double received = counted("kbi.factory.webhooks.received");
    final double rejected = counted("kbi.factory.webhooks.rejected");
    String repository = published("hooks-merge");
    checks.checkDue();
    github.end(repository, 1, true);

    assertThat(webhook(repository, "not the secret")).isEqualTo(401);
    assertThat(webhook(repository, null)).isEqualTo(401);
    checks.checkDue();
    assertThat(state(project, run)).isEqualTo("WAITING_FOR_MERGE");
    assertThat(counted("kbi.factory.webhooks.rejected")).isEqualTo(rejected + 2);

    assertThat(webhook(repository, SECRET)).isEqualTo(202);
    checks.checkDue();
    assertThat(state(project, run)).isEqualTo("COMPLETED");

    assertThat(webhook(repository, SECRET)).isEqualTo(202);
    checks.checkDue();
    assertThat(history().split("\"MERGED\"", -1)).hasSize(2);
    assertThat(counted("kbi.factory.webhooks.received")).isEqualTo(received + 2);
  }

  /** AC-002: a merge whose webhook never came is found by looking again. */
  @Test
  void findsMergeWithoutWebhook() throws Exception {
    String repository = published("hooks-dropped");
    checks.checkDue();
    github.end(repository, 1, true);
    checks.checkDue();
    assertThat(state(project, run)).isEqualTo("WAITING_FOR_MERGE");

    clock.advance(Duration.ofMinutes(6));
    checks.checkDue();

    assertThat(state(project, run)).isEqualTo("COMPLETED");
  }

  /** AC-003: a check runs once more, and its second failure returns the run to the agent. */
  @Test
  void rerunsFailedCheckOnceAndThenReturnsTheRun() throws Exception {
    String repository = published("hooks-checks");
    github.failCheck(repository, head(repository), "build", "github-actions");

    look(repository);
    look(repository);
    assertThat(state(project, run)).isEqualTo("WAITING_FOR_MERGE");
    assertThat(github.reruns(repository)).containsExactly(RERUN);

    github.failCheck(repository, head(repository), "build", "github-actions");
    look(repository);

    assertThat(state(project, run)).isEqualTo("WAITING_FOR_AGENT");
    assertThat(claim(project, run).rejection()).contains("build").contains("failed twice");

    // The pull request can still be merged by the team, which ends the run wherever it is.
    github.end(repository, 1, true);
    look(repository);
    assertThat(state(project, run)).isEqualTo("COMPLETED");
  }

  /** FR-004: another CI's check that GitHub does not let the factory rerun is left to the team. */
  @Test
  void asksTheTeamToRerunAnotherCiCheck() throws Exception {
    String repository = published("hooks-other");
    github.failCheck(repository, head(repository), "deploy preview", "another-ci");

    look(repository);
    look(repository);

    assertThat(github.reruns(repository)).hasSize(1).allMatch(path -> path.endsWith("/rerequest"));
    assertThat(github.comments(repository))
        .singleElement()
        .asString()
        .contains("deploy preview")
        .contains("cannot run it again");
    github.failCheck(repository, head(repository), "deploy preview", "another-ci");
    look(repository);
    assertThat(state(project, run)).isEqualTo("WAITING_FOR_AGENT");
  }

  /** AC-004: a commit made by hand is reported once, and no push starts a run. */
  @Test
  void reportsCommitMadeByHandAndStartsNoRun() throws Exception {
    String repository = published("hooks-manual");
    String branch = publication().get("branch").asString();
    String byHand = github.push(repository, branch, "NOTES.md", "Mine.\n");
    github.failCheck(repository, byHand, "build", "github-actions");
    github.push(repository, "main", "CHANGELOG.md", "Later.\n");

    look(repository);
    look(repository);

    assertThat(publication().get("unreviewedCommit").asString()).isEqualTo(byHand);
    assertThat(github.comments(repository)).singleElement().asString().contains(byHand);
    assertThat(github.reruns(repository)).isEmpty();
    assertThat(state(project, run)).isEqualTo("WAITING_FOR_MERGE");
    assertThat(
            body(perform(get("/v1/projects/{p}/runs", project), issuer.token(developer))
                    .andExpect(status().isOk())
                    .andReturn())
                .get("items"))
        .hasSize(1);

    github.end(repository, 1, false);
    look(repository);
    assertThat(state(project, run)).isEqualTo("STOPPED");
  }

  /** AC-005: the command line starts runs and records results, with the access checks of REST. */
  @Test
  void startsRunsAndRecordsResultsFromTheCommandLine() throws Exception {
    published("hooks-cli");

    assertThat(recorded("check-failed", "--check", "build", "--attempt", "ci-1"))
        .contains("RERUN_WANTED");
    assertThat(recorded("check-failed", "--check", "build", "--attempt", "ci-1")).contains("NONE");
    assertThat(recorded("merged")).contains("COMPLETED");
    assertThat(recorded("merged")).contains("NONE");
    assertThat(state(project, run)).isEqualTo("COMPLETED");

    Cli started = cli(developer, "start", project, "--input", "1");
    assertThat(started.code()).as(started.err()).isZero();
    assertThat(started.out()).contains("WAITING_FOR_AGENT");

    String outsider = unique("outsider");
    Cli refused = cli(outsider, "start", project, "--input", "1");
    assertThat(refused.code()).isEqualTo(1);
    assertThat(refused.err()).contains("404");
    assertThat(cli(outsider, "result", project, run, "closed").code()).isEqualTo(1);
    assertThat(cli(second, "result", project, run, "closed").err()).contains("403");
  }

  /** Publishes a run of a new repository and returns the repository's name. */
  private String published(String name) throws Exception {
    String repository = "acme/" + name;
    github.create(repository, Map.of("README.md", README));
    start(name, "record Order() {}");
    until("WAITING_FOR_MERGE");
    return repository;
  }

  private String head(String repository) throws Exception {
    return github.head(repository, publication().get("branch").asString()).orElseThrow();
  }

  /** A webhook about the repository arrives, and the factory looks. */
  private void look(String repository) throws Exception {
    assertThat(webhook(repository, SECRET)).isEqualTo(202);
    checks.checkDue();
  }

  private int webhook(String repository, @Nullable String secret) throws Exception {
    String body = "{\"action\":\"closed\",\"repository\":{\"full_name\":\"" + repository + "\"}}";
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create(address() + "/v1/webhooks/github"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body));
    if (secret != null) {
      request.header("X-Hub-Signature-256", "sha256=" + signature(secret, body));
    }
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }
  }

  private static String signature(String secret, String body) throws GeneralSecurityException {
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
    return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
  }

  private String address() {
    return "http://localhost:" + port;
  }

  private String recorded(String... result) {
    List<String> words = new ArrayList<>(List.of("result", project, run));
    words.addAll(List.of(result));
    Cli done = cli(developer, words.toArray(String[]::new));
    assertThat(done.code()).as(done.err()).isZero();
    return done.out();
  }

  private Cli cli(String subject, String... words) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();
    FactoryCli cli =
        new FactoryCli(
            Map.of("KBI_FACTORY_URL", address(), "KBI_FACTORY_TOKEN", issuer.token(subject)),
            new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8));
    int code = cli.run(List.of(words));
    return new Cli(
        code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
  }

  private record Cli(int code, String out, String err) {}
}
