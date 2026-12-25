package com.kbi.factory.adapter.in.web.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.SourceFile;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

/** Submitted code built in the sandbox (PRD-009). */
class SandboxIT extends SandboxApiTest {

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

  private void submit(
      AgentTask task, int baseVersion, String text, @Nullable List<String> libraries) {
    submit(
        task,
        baseVersion,
        new CodeChange(List.of(new SourceFile(ORDER, text)), List.of(), libraries));
  }
}
