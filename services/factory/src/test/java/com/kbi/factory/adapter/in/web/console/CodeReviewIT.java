package com.kbi.factory.adapter.in.web.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.SourceFile;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/**
 * The automated review of built code (PRD-010): the factory side, with a stand-in for the runner
 * that reports what the scanners and the mutation tests found.
 */
@TestPropertySource(properties = "factory.features.review=true")
class CodeReviewIT extends SandboxApiTest {

  private static final String TEST = "src/test/java/app/domain/OrderTest.java";
  private static final String REVIEW = "/v1/projects/{p}/runs/{r}/code-review";

  private static final String BOTH_TESTS =
      """
      class OrderTest {
        @Test
        @Tag("%s")
        void rejectsZero() {}

        @Test
        void keepsItsQuantity() {}
      }
      """
          .formatted("BR-001");

  private static final String ONE_TEST =
      """
      class OrderTest {
        @Test
        @Tag("%s")
        void rejectsZero() {}
      }
      """
          .formatted("BR-001");

  /** AC-002, AC-003: findings and rule gaps send the run back and are listed. */
  @Test
  void returnsTheRunForSecretsSecurityFindingsAndRuleGaps() throws Exception {
    submit(held(twoRules()), 0, code("record Order() {}", BOTH_TESTS));
    perform(get(REVIEW, project, run), issuer.token(developer)).andExpect(status().isNotFound());

    JsonNode build = claimed();
    assertThat(build.get("review").get("rules"))
        .extracting(JsonNode::asString)
        .containsExactly("BR-001");
    passed(
        build,
        List.of(
            finding("SECRET", "aws-access-token", "HIGH"),
            finding("SECURITY", "kbi.sql-injection", "HIGH"),
            finding("SECURITY", "kbi.weak-hash", "LOW")),
        List.of(Map.of("rule", "BR-001", "covered", 2, "detected", 0)));
    until("WAITING_FOR_AGENT");

    JsonNode review = review();
    assertThat(review.get("blocking").asBoolean()).isTrue();
    assertThat(review.get("findings"))
        .extracting(found -> found.get("blocking").asBoolean())
        .containsExactly(true, true, false);
    assertThat(review.get("rules"))
        .extracting(rule -> rule.get("rule").asString() + " " + rule.get("status").asString())
        .containsExactly("BR-001 WEAK", "BR-002 UNTESTED");
    assertThat(failedAttempts()).isEqualTo(1);

    JsonNode reported = reportThroughTheTool().get("review");
    assertThat(reported.get("blocking").asBoolean()).isTrue();
    assertThat(reported.get("findings").asString())
        .contains("BLOCKS SECRET HIGH " + ORDER + ":3 aws-access-token");
    assertThat(
            metrics
                .get("kbi.factory.reviews.findings")
                .tags("kind", "secret", "blocking", "true")
                .counter()
                .count())
        .isGreaterThanOrEqualTo(1);
  }

  /** AC-004: a clean review completes the run and keeps the deleted test with its version. */
  @Test
  void completesTheCleanRunAndListsTheDeletedTest() throws Exception {
    AgentTask task = held();
    submit(task, 0, code("record Order() {}", BOTH_TESTS));
    passed(claimed(), List.of(), List.of(Map.of("rule", "BR-001", "covered", 2, "detected", 1)));
    until("WAITING_FOR_AGENT");
    assertThat(review().get("deletedTests")).isEmpty();

    submit(claim(project, run), 1, code("record Order(int quantity) {}", ONE_TEST));
    passed(claimed(), List.of(), List.of(Map.of("rule", "BR-001", "covered", 2, "detected", 2)));
    until("COMPLETED");

    JsonNode review = review();
    assertThat(review.get("blocking").asBoolean()).isFalse();
    assertThat(review.get("codeVersion").asInt()).isEqualTo(2);
    assertThat(review.get("deletedTests"))
        .extracting(JsonNode::asString)
        .containsExactly("app.domain.OrderTest#keepsItsQuantity");
    assertThat(
            database.count(
                "select count(*) from code_review r join code_version v"
                    + " on v.run_id = r.run_id and v.version_number = r.version_number"
                    + " where r.run_id = ?::uuid and r.tree_sha256 = v.tree_sha256",
                run))
        .isEqualTo(2);
  }

  /** FR-001: a build that passed without the review asked for counts for nothing. */
  @Test
  void treatsPassWithoutReviewAsOutage() throws Exception {
    submit(held(), 0, code("record Order() {}", ONE_TEST));

    for (int outage = 1; outage <= 3; outage++) {
      report(claimed(), "PASSED", List.of(), List.of());
    }
    // The third outage pauses the run, so no build of it is left for other tests to claim.
    until("PAUSED");

    assertThat(latest().status()).isEqualTo(BuildStatus.OUTAGE);
    assertThat(failedAttempts()).isZero();
  }

  private Map<String, Object> twoRules() {
    Map<String, Object> spec = answeredSpec();
    spec.put(
        "rules",
        List.of(
            Map.of("id", "BR-001", "statement", "A quantity is positive."),
            Map.of("id", "BR-002", "statement", "An order is placed once.")));
    return spec;
  }

  private static CodeChange code(String order, String test) {
    return new CodeChange(
        List.of(new SourceFile(ORDER, order), new SourceFile(TEST, test)), List.of(), null);
  }

  private static Map<String, Object> finding(String kind, String rule, String severity) {
    return Map.of(
        "kind", kind, "rule", rule, "severity", severity, "path", ORDER, "line", 3, "message", "m");
  }

  private void passed(
      JsonNode build, List<Map<String, Object>> findings, List<Map<String, Object>> rules)
      throws Exception {
    send(
        build,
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
            Map.of("findings", findings, "rules", rules)));
  }

  private JsonNode review() throws Exception {
    return body(
        perform(get(REVIEW, project, run), issuer.token(developer))
            .andExpect(status().isOk())
            .andReturn());
  }
}
