package com.kbi.sandbox.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.sandbox.domain.model.BuildOutcome;
import com.kbi.sandbox.domain.model.BuildVerdict;
import com.kbi.sandbox.domain.model.BuildWork;
import com.kbi.sandbox.domain.model.Finding;
import com.kbi.sandbox.domain.model.FindingKind;
import com.kbi.sandbox.domain.model.MutationResult;
import com.kbi.sandbox.domain.model.PhaseResult;
import com.kbi.sandbox.domain.model.ReviewOrder;
import com.kbi.sandbox.domain.model.ReviewReport;
import com.kbi.sandbox.domain.model.RuleMutants;
import com.kbi.sandbox.domain.model.ScanResult;
import com.kbi.sandbox.domain.model.Severity;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BuildServiceTest {

  private final FakeSandbox sandbox = new FakeSandbox();
  private final BuildService builds =
      new BuildService(
          sandbox,
          sandbox,
          sandbox,
          Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
          new BuildService.Limits(Duration.ofMinutes(15), Duration.ofMinutes(10)));

  private BuildVerdict build() {
    return builds.build(new BuildWork(UUID.randomUUID(), List.of(), List.of(), null));
  }

  private BuildVerdict review(String... rules) {
    return builds.build(
        new BuildWork(UUID.randomUUID(), List.of(), List.of(), new ReviewOrder(List.of(rules))));
  }

  /** PRD-010 FR-001, FR-003: what built is scanned and its rules' tests are mutation tested. */
  @Test
  void reviewsWhatBuiltWhenAsked() {
    Finding found =
        new Finding(FindingKind.SECRET, "private-key", Severity.HIGH, "src/key", 1, "A key");
    sandbox.scanned = new ScanResult(new PhaseResult(0, false, false, ""), List.of(found));

    BuildVerdict verdict = review("BR-001");

    assertThat(verdict.outcome()).isEqualTo(BuildOutcome.PASSED);
    ReviewReport report = Objects.requireNonNull(verdict.review());
    assertThat(report.findings()).containsExactly(found);
    assertThat(report.rules()).containsExactly(new RuleMutants("BR-001", 4, 3));
    assertThat(sandbox.calls)
        .containsExactly("open", "build 900", "test", "scan 600", "mutate BR-001", "close");
  }

  @Test
  void onlyScansWhenNoRuleIsTested() {
    assertThat(Objects.requireNonNull(review().review()).rules()).isEmpty();
    assertThat(sandbox.calls).doesNotContain("mutate ");
  }

  @Test
  void doesNotReviewWhatDidNotBuild() {
    sandbox.tested = new PhaseResult(1, false, false, "[ERROR] failed");

    assertThat(review("BR-001").review()).isNull();
    assertThat(sandbox.calls).containsExactly("open", "build 900", "test", "close");
  }

  /** A scanner that fails says nothing about the code. */
  @Test
  void isAnOutageWhenTheScansDoNotEnd() {
    sandbox.scanned = new ScanResult(new PhaseResult(2, false, false, "crash"), List.of());

    BuildVerdict verdict = review("BR-001");

    assertThat(verdict.outcome()).isEqualTo(BuildOutcome.OUTAGE);
    assertThat(verdict.errors()).containsExactly("The code could not be scanned");
  }

  /** PRD-010 NFR-001. */
  @Test
  void failsWhenTheReviewTakesTooLong() {
    sandbox.mutated = new MutationResult(new PhaseResult(137, true, false, ""), List.of());

    assertThat(review("BR-001").errors())
        .containsExactly("The build was stopped after 600 seconds");
  }

  @Test
  void refusesRuleThatIsNotRuleNumber() {
    assertThatThrownBy(() -> new ReviewOrder(List.of("BR-001; rm -rf /")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /** PRD-009 FR-004. */
  @Test
  void passesWhenTheBuildAndTheTestsDo() {
    BuildVerdict verdict = build();

    assertThat(verdict.outcome()).isEqualTo(BuildOutcome.PASSED);
    assertThat(verdict.log()).isEqualTo("built tested");
    assertThat(sandbox.calls).containsExactly("open", "build 900", "test", "close");
    assertThat(sandbox.measured).containsExactly(BuildOutcome.PASSED);
  }

  @Test
  void failsWithTheErrorsOfTheBuildAndDoesNotTest() {
    sandbox.built = new PhaseResult(1, false, false, "[ERROR] A.java does not compile");

    BuildVerdict verdict = build();

    assertThat(verdict.outcome()).isEqualTo(BuildOutcome.FAILED);
    assertThat(verdict.errors()).containsExactly("A.java does not compile");
    assertThat(sandbox.calls).containsExactly("open", "build 900", "close");
  }

  /** PRD-009 AC-001, NFR-001. */
  @Test
  void saysWhenTheBuildWasStoppedAtTheLimit() {
    sandbox.tested = new PhaseResult(137, true, false, "endless");

    assertThat(build().errors()).containsExactly("The build was stopped after 900 seconds");
    assertThat(sandbox.calls).endsWith("close");
  }

  @Test
  void saysWhenTheBuildRanOutOfMemory() {
    sandbox.built = new PhaseResult(137, false, true, "");

    assertThat(build().errors()).containsExactly("The build ran out of memory");
  }

  /** PRD-009 AC-003, FR-003: found before anything runs. */
  @Test
  void namesTheRequestedLibraryThatTheMirrorDoesNotHave() {
    sandbox.missing = List.of("com.example:unknown:1.0");

    BuildVerdict verdict = build();

    assertThat(verdict.outcome()).isEqualTo(BuildOutcome.LIBRARY_MISSING);
    assertThat(verdict.missingLibraries()).containsExactly("com.example:unknown:1.0");
    assertThat(sandbox.calls).isEmpty();
  }

  @Test
  void namesTheLibraryThatTheBuildDidNotFind() {
    sandbox.built =
        new PhaseResult(1, false, false, "[ERROR] a:b:jar:1 was not found in http://mirror");

    assertThat(build().missingLibraries()).containsExactly("a:b:jar:1");
  }

  /** PRD-009 FR-006: an outage does not judge the code. */
  @Test
  void isAnOutageWhenTheSandboxIsNotThere() {
    sandbox.unavailable = "no engine";

    BuildVerdict verdict = build();

    assertThat(verdict.outcome()).isEqualTo(BuildOutcome.OUTAGE);
    assertThat(verdict.errors()).containsExactly("The sandbox is not available: no engine");
  }

  /** A library that did not arrive is not a library that is missing. */
  @Test
  void isAnOutageWhenTheMirrorCouldNotFetchTheLibrary() {
    sandbox.built =
        new PhaseResult(
            1,
            false,
            false,
            "[ERROR] a:b:pom:1 (absent): Could not transfer artifact a:b:pom:1 from/to sandbox"
                + " (http://mirror:8080/central): status code: 502");

    BuildVerdict verdict = build();

    assertThat(verdict.outcome()).isEqualTo(BuildOutcome.OUTAGE);
    assertThat(verdict.errors()).containsExactly("The library mirror could not fetch a library");
  }

  @Test
  void isAnOutageWhenTheMirrorStopsAnsweringDuringTheBuild() {
    sandbox.built = new PhaseResult(1, false, false, "[ERROR] a:b:jar:1 was not found in x");
    sandbox.reachable = false;

    assertThat(build().outcome()).isEqualTo(BuildOutcome.OUTAGE);
  }
}
