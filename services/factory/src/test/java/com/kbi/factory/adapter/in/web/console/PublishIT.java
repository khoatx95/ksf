package com.kbi.factory.adapter.in.web.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.support.Submissions;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/** Publishing the approved code and spec as a pull request (PRD-012). */
@TestPropertySource(
    properties = {
      "factory.features.review=true",
      "factory.features.code-approval=true",
      "factory.features.publish=true",
      "factory.publish.app-id=12345",
      "factory.publish.repositories=published-exact=acme/exact,published-migration=acme/migration,"
          + "published-edited=acme/edited,published-crash=acme/crash,"
          + "published-again=acme/again",
      "factory.runs.retry-delay=100ms",
      // The tests run the reminder work themselves.
      "factory.reminders.check-interval=1h",
      "factory.reminders.mail-interval=1h"
    })
class PublishIT extends PublishedRunApiTest {

  /** AC-001 and AC-005: the pull request holds what was approved, and the token one repository. */
  @Test
  void opensOnePullRequestWithExactlyWhatWasApproved() throws Exception {
    final double completed = counted("kbi.factory.publishes.completed");
    Map<String, String> built = approved("exact", "record Order() {}");
    until("COMPLETED");

    String branch = publication().get("branch").asString();
    Map<String, String> expected = new TreeMap<>(built);
    Map<String, String> published = new TreeMap<>(github.files("acme/exact", branch));
    String spec =
        published.keySet().stream()
            .filter(path -> path.startsWith("docs/spec/spec-"))
            .findFirst()
            .orElseThrow();
    assertThat(json.readTree(published.remove(spec)).isObject()).isTrue();
    assertThat(published).containsExactlyEntriesOf(expected);
    assertThat(github.mode("acme/exact", branch, "mvnw")).isEqualTo("100755");
    assertThat(github.mode("acme/exact", branch, ORDER)).isEqualTo("100644");
    assertThat(github.parents("acme/exact", github.head("acme/exact", branch).orElseThrow()))
        .containsExactly(github.head("acme/exact", "main").orElseThrow());

    assertThat(github.pulls("acme/exact")).hasSize(1);
    JsonNode publication = conforming(publication(), "Publication");
    assertThat(publication.get("state").asString()).isEqualTo("PUBLISHED");
    assertThat(publication.get("pullRequestNumber").asInt()).isEqualTo(1);
    assertThat(publication.get("pullRequestUrl").asString()).endsWith("/pull/1");
    assertThat(counted("kbi.factory.publishes.completed")).isEqualTo(completed + 1);

    assertThat(github.tokenRequests())
        .anySatisfy(request -> assertThat(request.get("repositories")).isEqualTo(List.of("exact")));
    assertThat(readWith(github.tokenFor("acme/exact"), "acme/exact")).isEqualTo(200);
    github.create("acme/other", Map.of("README.md", README));
    assertThat(readWith(github.tokenFor("acme/exact"), "acme/other")).isEqualTo(404);
  }

  /** AC-002: a migration version that main already has sends the run back to the agent. */
  @Test
  void returnsTheRunWhenMainHasTheMigrationVersion() throws Exception {
    final double conflicted = counted("kbi.factory.publishes.conflicted");
    github.create(
        "acme/migration",
        Map.of(
            "README.md",
            README,
            "src/main/resources/db/migration/V1__other.sql",
            "create table other (id int);"));
    start("migration", "record Order() {}");

    until("WAITING_FOR_AGENT");

    JsonNode publication = publication();
    assertThat(publication.get("state").asString()).isEqualTo("CONFLICTED");
    assertThat(publication.get("problem").asString())
        .contains("V1__create_order.sql has a version that main already has");
    assertThat(claim(project, run).rejection()).contains("V1__create_order.sql");
    assertThat(github.head("acme/migration", publication.get("branch").asString())).isEmpty();
    assertThat(github.pulls("acme/migration")).isEmpty();
    assertThat(counted("kbi.factory.publishes.conflicted")).isEqualTo(conflicted + 1);
  }

  /** AC-003: a commit made by hand pauses the run and stays. */
  @Test
  void pausesForCommitsMadeByHandAndLeavesThem() throws Exception {
    github.create("acme/edited", Map.of("README.md", README));
    start("edited", "record Order() {}");
    github.refusePulls(1);
    jobs.runDueJobs();
    String branch = publication().get("branch").asString();
    String byHand = github.push("acme/edited", branch, "NOTES.md", "Mine.\n");

    until("PAUSED");

    assertThat(github.head("acme/edited", branch)).contains(byHand);
    assertThat(publication().get("state").asString()).isEqualTo("BLOCKED");
    assertThat(publication().get("problem").asString()).contains("did not make");
    assertThat(github.pulls("acme/edited")).isEmpty();

    github.delete("acme/edited", branch);
    act("resume").andExpect(status().isOk());
    until("COMPLETED");
    assertThat(github.files("acme/edited", branch)).doesNotContainKey("NOTES.md");
    assertThat(github.pulls("acme/edited")).hasSize(1);
  }

  /** AC-004: a step that dies after GitHub opened the pull request opens no second one. */
  @Test
  void opensOnlyOnePullRequestWhenTheAnswerIsLost() throws Exception {
    github.create("acme/crash", Map.of("README.md", README));
    start("crash", "record Order() {}");
    github.loseNextPullAnswer();

    until("COMPLETED");

    String branch = publication().get("branch").asString();
    assertThat(github.pulls("acme/crash")).hasSize(1);
    assertThat(github.parents("acme/crash", github.head("acme/crash", branch).orElseThrow()))
        .containsExactly(github.head("acme/crash", "main").orElseThrow());
  }

  /** FR-003: a later version is a new commit on the branch, which also takes main along. */
  @Test
  void addsCommitsWhenItPublishesAgain() throws Exception {
    github.create("acme/again", Map.of("README.md", README));
    start("again", "record Order() {}");
    github.refusePulls(3);
    until("PAUSED");
    String branch = publication().get("branch").asString();
    final String first = github.head("acme/again", branch).orElseThrow();
    final String main = github.push("acme/again", "main", "CHANGELOG.md", "Later.\n");

    act("design-redo").andExpect(status().isOk());
    AgentTask redo = claim(project, run);
    submitDesign(
        project, run, redo, submitSpec(project, redo, answeredSpec()), Submissions.CONTRACT);
    approve(developer, authenticator, project, run).andExpect(status().isOk());
    until("WAITING_FOR_AGENT");
    submit(claim(project, run), 1, code("record Order(long quantity) {}"));
    approveCode();
    until("COMPLETED");

    String second = github.head("acme/again", branch).orElseThrow();
    assertThat(github.parents("acme/again", second)).containsExactly(first, main);
    assertThat(github.files("acme/again", branch))
        .containsEntry(ORDER, "record Order(long quantity) {}")
        .containsEntry("CHANGELOG.md", "Later.\n");
    assertThat(github.pulls("acme/again")).hasSize(1);
  }

  /** FR-006: without a repository of its own, a project publishes nowhere. */
  @Test
  void pausesWhenTheProjectHasNoRepository() throws Exception {
    start("", "record Order() {}");

    until("PAUSED");

    assertThat(history()).contains("PUBLISH_BLOCKED").contains("No repository is set");
  }

  /** Takes a run of the named project to the approval of its code, ready to publish. */
  private Map<String, String> approved(String repository, String order) throws Exception {
    github.create("acme/" + repository, Map.of("README.md", README));
    return start(repository, order);
  }

  private int readWith(String token, String repository) throws Exception {
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client
          .send(
              HttpRequest.newBuilder(
                      URI.create(github.url() + "/repos/" + repository + "/git/ref/heads/main"))
                  .header("Authorization", "Bearer " + token)
                  .build(),
              HttpResponse.BodyHandlers.discarding())
          .statusCode();
    }
  }
}
