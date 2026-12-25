package com.kbi.sandbox.adapter.out.docker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.kbi.sandbox.application.port.out.SandboxSession;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.PhaseResult;
import com.kbi.sandbox.domain.model.ProjectFile;
import com.kbi.sandbox.support.Engine;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;

/** The sandbox on a real engine, with shell scripts in place of the Maven build. */
class DockerSandboxIT {

  private static final GenericContainer<?> MIRROR = Engine.mirror();
  private static final Duration LONG = Duration.ofMinutes(2);

  /** Each check prints its name when the sandbox is as it has to be. */
  private static final String PROBE =
      """
      check() { name=$1; shift; if "$@" >/dev/null 2>&1; then echo "ok $name"; \
      else echo "FAILED $name"; fi; }
      check user test "$(id -u)" = 1000
      check no-capabilities grep -q '^CapEff:.0000000000000000' /proc/self/status
      check no-new-privileges grep -q '^NoNewPrivs:.1' /proc/self/status
      check no-engine-socket test ! -e /var/run/docker.sock
      check no-default-route sh -c '! ip route | grep -q default'
      check no-way-out sh -c '! nc -z -w 3 1.1.1.1 443'
      check no-secrets sh -c '! env | grep -qiE "secret|password|token|credential"'
      check database pg_isready -h db -U postgres
      check mirror nc -z -w 3 mirror 8080
      check settings grep -q 'http://mirror:8080/central' /tmp/settings.xml
      check project grep -q 'hello' /tmp/work/src/A.java
      mkdir -p /tmp/work/target && echo built-here > /tmp/work/target/app.jar
      touch /tmp/work/left-by-the-build
      """;

  private static final String OUTSIDE =
      """
      cat /tmp/work/target/app.jar
      test ! -e /tmp/work/left-by-the-build && echo fresh-files
      pg_isready -h db -U postgres
      """;

  @BeforeAll
  static void start() {
    MIRROR.start();
  }

  @AfterAll
  static void stop() {
    MIRROR.stop();
  }

  private static DockerSandbox sandbox(String scope, String build, String test, URI host) {
    return Engine.sandbox(
        Engine.api(host),
        new SandboxSettings(
            scope,
            new SandboxSettings.Images(Engine.IMAGE, Engine.IMAGE, Engine.IMAGE, Engine.IMAGE),
            new SandboxSettings.Limits(
                "", 256L * 1024 * 1024, 1_000_000_000L, 256, Duration.ofSeconds(60)),
            MIRROR.getContainerId(),
            "http://mirror:8080",
            new SandboxSettings.Commands(build, test, "true", "true", "true", "target/app.jar")));
  }

  private static String scope() {
    return "it-" + UUID.randomUUID().toString().substring(0, 8);
  }

  private static List<ProjectFile> project() {
    return List.of(new ProjectFile("src/A.java", "hello"));
  }

  /** PRD-009 AC-002, AC-006, NFR-002; FR-001. */
  @Test
  void givesTheBuildNoRouteOutNoSecretsAndNoEngine() {
    String scope = scope();
    PhaseResult built;
    PhaseResult tested;
    try (SandboxSession session =
        sandbox(scope, PROBE, OUTSIDE, Engine.host()).open(UUID.randomUUID())) {
      built = session.build(project(), LONG);
      tested = session.test(project(), LONG);
    }

    assertThat(built.log()).doesNotContain("FAILED");
    assertThat(built.log().lines().filter(line -> line.startsWith("ok "))).hasSize(11);
    assertThat(built.succeeded()).isTrue();
    assertThat(tested.log()).contains("built-here", "fresh-files", "accepting connections");
    assertThat(Engine.leftovers(scope)).isEmpty();
  }

  /** PRD-009 AC-001, NFR-001. */
  @Test
  void stopsAnEndlessBuildAtItsLimitAndLeavesNothing() {
    String scope = scope();
    PhaseResult result;
    try (SandboxSession session =
        sandbox(scope, "echo started; sleep 600", "true", Engine.host()).open(UUID.randomUUID())) {
      result = session.build(project(), Duration.ofSeconds(3));
    }

    assertThat(result.timedOut()).isTrue();
    assertThat(result.log()).contains("started");
    assertThat(Engine.leftovers(scope)).isEmpty();
  }

  @Test
  @Tag("JOB-007")
  void removesWhatAnEarlierRunLeft() {
    String scope = scope();
    DockerSandbox sandbox = sandbox(scope, "sleep 600", "true", Engine.host());
    sandbox.open(UUID.randomUUID());
    assertThat(Engine.leftovers(scope)).hasSize(2);

    sandbox.removeLeftovers();

    assertThat(Engine.leftovers(scope)).isEmpty();
  }

  @Test
  void reportsAnEngineThatIsNotThere() {
    DockerSandbox sandbox =
        sandbox(scope(), "true", "true", URI.create("unix:///nonexistent/docker.sock"));

    assertThatExceptionOfType(SandboxUnavailableException.class)
        .isThrownBy(() -> sandbox.open(UUID.randomUUID()));
  }
}
