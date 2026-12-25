package com.kbi.sandbox.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class MavenLogTest {

  private static final String FAILED_TESTS =
      """
      [INFO] Compiling 12 source files
      [ERROR] Tests run: 3, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 2.1 s <<< FAILURE!
      [ERROR] Failures:\s
      [ERROR]   OrderApiIT.createsAnOrder:41 expected: 201 but was: 200
      [ERROR] /tmp/work/src/main/java/app/Order.java:[12,8] cannot find symbol
      [ERROR]
      [ERROR] Please refer to /tmp/work/target/surefire-reports for the individual test results.
      [ERROR] See /tmp/work/target/failsafe-reports for the individual test results.
      [ERROR] See dump files (if any exist) [date].dump.
      [ERROR] -> [Help 1]
      [ERROR] To see the full stack trace of the errors, re-run Maven with the -e switch.
      """;

  /** PRD-009 AC-004, AC-005 of the factory's report: the failed tests are read first. */
  @Test
  void listsTheFailedTestsFirstAndDropsTheAdviceOfMaven() {
    assertThat(MavenLog.errors(FAILED_TESTS))
        .containsExactly(
            "Failures:",
            "OrderApiIT.createsAnOrder:41 expected: 201 but was: 200",
            "Tests run: 3, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 2.1 s <<< FAILURE!",
            "src/main/java/app/Order.java:[12,8] cannot find symbol");
  }

  @Test
  void keepsTheReportShortWhateverTheLogSays() {
    String log =
        IntStream.range(0, 300)
            .mapToObj(line -> "[ERROR] problem " + line + " " + "x".repeat(900))
            .collect(Collectors.joining("\n"));

    List<String> errors = MavenLog.errors(log);

    assertThat(errors).hasSize(100).allSatisfy(line -> assertThat(line).hasSize(500));
  }

  @Test
  void findsTheArtifactsTheRepositoryDidNotHave() {
    String log =
        """
        [ERROR] Could not find artifact com.example:unknown:jar:1.0 in sandbox (http://mirror:8080)
        [ERROR] com.example:other:pom:2.0 was not found in http://mirror:8080/central
        [ERROR] Could not resolve dependencies: org.demo:thing:jar:3.0 (absent)
        [ERROR] Could not find artifact com.example:unknown:jar:1.0 in sandbox (http://mirror:8080)
        """;

    assertThat(MavenLog.missingArtifacts(log))
        .containsExactly(
            "com.example:unknown:jar:1.0", "com.example:other:pom:2.0", "org.demo:thing:jar:3.0");
  }

  @Test
  void findsNoMissingArtifactInAnOrdinaryFailure() {
    assertThat(MavenLog.missingArtifacts(FAILED_TESTS)).isEmpty();
  }
}
