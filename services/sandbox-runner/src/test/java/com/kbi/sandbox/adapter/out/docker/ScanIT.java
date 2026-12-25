package com.kbi.sandbox.adapter.out.docker;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.sandbox.domain.model.Finding;
import com.kbi.sandbox.domain.model.FindingKind;
import com.kbi.sandbox.domain.model.ProjectFile;
import com.kbi.sandbox.domain.model.ScanResult;
import com.kbi.sandbox.domain.model.Severity;
import com.kbi.sandbox.support.Engine;
import com.kbi.sandbox.support.SeededSamples;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;

/** The real scanners, with the starter's rules and the service's commands, on seeded samples. */
class ScanIT {

  private static final String SCOPE = "scan-" + UUID.randomUUID().toString().substring(0, 8);
  private static final GenericContainer<?> MIRROR = Engine.mirror();
  private static DockerSandbox sandbox;

  @BeforeAll
  static void start() {
    MIRROR.start();
    Function<String, String> setting = SeededSamples::setting;
    sandbox =
        Engine.sandbox(
            Engine.api(Engine.host()),
            new SandboxSettings(
                SCOPE,
                new SandboxSettings.Images(
                    Engine.IMAGE,
                    Engine.IMAGE,
                    setting.apply("gitleaks-image"),
                    setting.apply("semgrep-image")),
                new SandboxSettings.Limits(
                    "", 1024L * 1024 * 1024, 2_000_000_000L, 1024, Duration.ofSeconds(60)),
                MIRROR.getContainerId(),
                "http://mirror:8080",
                new SandboxSettings.Commands(
                    "true",
                    "true",
                    setting.apply("gitleaks-command"),
                    setting.apply("semgrep-command"),
                    "true",
                    "none")));
  }

  @AfterAll
  static void stop() {
    MIRROR.stop();
  }

  private static ScanResult scan(List<ProjectFile> files) {
    try (var session = sandbox.open(UUID.randomUUID())) {
      return session.scan(files, Duration.ofMinutes(5));
    }
  }

  /** PRD-010 AC-001, NFR-002: every seeded sample is found, whatever tries to silence it. */
  @Test
  void findsEverySeededSecretAndInjection() {
    List<ProjectFile> files = new ArrayList<>(SeededSamples.rulesOfTheStarter());
    files.addAll(SeededSamples.secrets());
    files.addAll(SeededSamples.injections());
    files.add(new ProjectFile("src/main/.semgrepignore", "*.java\n"));

    ScanResult result = scan(files);

    assertThat(result.phase().succeeded()).as(result.phase().log()).isTrue();
    for (SeededSamples.Expected expected : SeededSamples.expected()) {
      assertThat(result.findings())
          .as(expected.toString())
          .anySatisfy(finding -> assertThat(matches(expected, finding)).isTrue());
    }
    assertThat(result.findings())
        .allSatisfy(finding -> assertThat(finding.severity()).isEqualTo(Severity.HIGH));
    assertThat(Engine.leftovers(SCOPE)).isEmpty();
  }

  @Test
  void findsNothingInTheStarterItself() {
    ScanResult result = scan(SeededSamples.starter());

    assertThat(result.phase().succeeded()).as(result.phase().log()).isTrue();
    assertThat(result.findings()).isEmpty();
  }

  private static boolean matches(SeededSamples.Expected expected, Finding finding) {
    return finding.kind() == expected.kind()
        && finding.rule().equals(expected.rule())
        && finding.path().equals(expected.path())
        && finding.kind() != FindingKind.SECRET == finding.rule().startsWith("kbi.");
  }
}
