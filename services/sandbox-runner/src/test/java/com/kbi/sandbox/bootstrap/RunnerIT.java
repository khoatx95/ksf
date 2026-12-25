package com.kbi.sandbox.bootstrap;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.awaitility.Awaitility.await;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.kbi.sandbox.application.port.in.TakeWorkUseCase;
import com.kbi.sandbox.application.port.out.LibraryMirror;
import com.kbi.sandbox.application.port.out.WorkQueue;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.BuildVerdict;
import com.kbi.sandbox.domain.model.Library;
import com.kbi.sandbox.support.Engine;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;

/**
 * The whole runner against a stand-in factory, identity provider and mirror, with builds as shell
 * scripts on the real engine.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
@AutoConfigureTracing
class RunnerIT {

  private static final String SECRET = "runner-client-secret-value";
  private static final String TOKEN = "runner-access-token-value";
  private static final String CLAIMS = "/v1/internal/sandbox/claims";
  private static final String SCOPE = "it-" + UUID.randomUUID().toString().substring(0, 8);
  private static final WireMockServer OTHERS =
      new WireMockServer(WireMockConfiguration.options().dynamicPort());
  private static final WireMockServer ELSEWHERE =
      new WireMockServer(WireMockConfiguration.options().dynamicPort());
  private static final GenericContainer<?> MIRROR = Engine.mirror();

  static {
    OTHERS.start();
    ELSEWHERE.start();
    MIRROR.start();
  }

  @Autowired private MeterRegistry meters;
  @Autowired private TakeWorkUseCase work;
  @Autowired private WorkQueue queue;
  @Autowired private LibraryMirror mirror;
  @LocalServerPort private int port;

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    registry.add("sandbox.runner.factory-url", OTHERS::baseUrl);
    registry.add("sandbox.runner.identity.token-uri", () -> OTHERS.baseUrl() + "/token");
    registry.add("sandbox.runner.identity.client-id", () -> "sandbox-runner");
    registry.add("sandbox.runner.identity.client-secret", () -> SECRET);
    registry.add("sandbox.runner.poll-interval", () -> "200ms");
    registry.add("sandbox.runner.http.read-timeout", () -> "1s");
    registry.add("sandbox.runner.scope", () -> SCOPE);
    registry.add("sandbox.runner.mirror.url", () -> OTHERS.baseUrl() + "/mirror");
    registry.add("sandbox.runner.mirror.container", MIRROR::getContainerId);
    registry.add("sandbox.runner.docker.host", () -> Engine.host().toString());
    registry.add("sandbox.runner.docker.build-image", () -> Engine.IMAGE);
    registry.add("sandbox.runner.docker.database-image", () -> Engine.IMAGE);
    registry.add(
        "sandbox.runner.docker.build-command",
        () -> "mkdir /tmp/work/target && cp /tmp/work/pom.xml /tmp/work/target/app.jar");
    registry.add("sandbox.runner.docker.test-command", () -> "test -f /tmp/work/target/app.jar");
    registry.add("sandbox.runner.limits.memory", () -> "256MB");
    registry.add("sandbox.runner.limits.cpus", () -> "1");
    registry.add("sandbox.runner.limits.processes", () -> "256");
  }

  @AfterAll
  static void stop() {
    MIRROR.stop();
    OTHERS.stop();
    ELSEWHERE.stop();
  }

  @BeforeEach
  void stubs() {
    ELSEWHERE.resetAll();
    OTHERS.resetAll();
    OTHERS.stubFor(
        post("/token")
            .willReturn(okJson("{\"access_token\":\"" + TOKEN + "\",\"expires_in\":30}")));
    OTHERS.stubFor(post(CLAIMS).willReturn(aResponse().withStatus(200)));
    OTHERS.stubFor(put(urlMatching(".*/result")).willReturn(aResponse().withStatus(204)));
    OTHERS.stubFor(get(urlMatching("/mirror/.*")).willReturn(aResponse().withStatus(200)));
  }

  /** The factory gives one build, once. */
  private UUID offerBuild(String libraries) {
    UUID id = UUID.randomUUID();
    OTHERS.stubFor(
        post(CLAIMS)
            .inScenario("one build")
            .whenScenarioStateIs(Scenario.STARTED)
            .withRequestBody(matchingJsonPath("$.freeSlots", equalTo("1")))
            .willReturn(
                okJson(
                    "{\"buildId\":\""
                        + id
                        + "\",\"files\":[{\"path\":\"pom.xml\",\"text\":\"<project/>\"}],"
                        + "\"libraries\":["
                        + libraries
                        + "]}"))
            .willSetStateTo("given"));
    return id;
  }

  private static String result(UUID id) {
    return "/v1/internal/sandbox/builds/" + id + "/result";
  }

  private static void awaitReport(UUID id, String outcome) {
    await()
        .atMost(Duration.ofMinutes(2))
        .untilAsserted(() ->
            OTHERS.verify(
                putRequestedFor(urlEqualTo(result(id)))
                    .withRequestBody(matchingJsonPath("$.outcome", equalTo(outcome)))));
  }

  private static int claims() {
    return OTHERS.findAll(postRequestedFor(urlEqualTo(CLAIMS))).size();
  }

  private static void awaitMoreClaims() {
    int before = claims();
    await().atMost(Duration.ofSeconds(20)).until(() -> claims() > before + 1);
  }

  private HttpResponse<String> readiness() throws IOException, InterruptedException {
    try (HttpClient client = HttpClient.newHttpClient()) {
      URI uri = URI.create("http://localhost:" + port + "/actuator/health/readiness");
      return client.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString());
    }
  }

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void startsWithAllItsParts() {
    assertThat(work).isNotNull();
    assertThat(queue).isNotNull();
    assertThat(mirror).isNotNull();
  }

  /** PRD-009 FR-001, FR-004. */
  @Test
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  @Tag("JOB-001")
  @Tag("OBS-001")
  @Tag("OBS-003")
  void takesTheBuildRunsItAndReportsThatItPassed() {
    UUID id = offerBuild("");

    awaitReport(id, "PASSED");

    OTHERS.verify(
        postRequestedFor(urlEqualTo("/token"))
            .withHeader("Content-Type", matching("application/x-www-form-urlencoded.*"))
            .withRequestBody(matching(".*grant_type=client_credentials.*")));
    OTHERS.verify(
        postRequestedFor(urlEqualTo(CLAIMS))
            .withHeader("Authorization", equalTo("Bearer " + TOKEN))
            .withHeader("Content-Type", equalTo("application/json"))
            .withRequestBody(equalToJson("{\"holding\":[],\"freeSlots\":1}")));
    assertThat(meters.get("kbi.sandbox.builds").tag("outcome", "passed").timer().count())
        .isPositive();
    assertThat(meters.get("http.client.requests").tag("outcome", "SUCCESS").timers()).isNotEmpty();
    assertThat(Engine.leftovers(SCOPE)).isEmpty();
  }

  /** PRD-009 AC-003. */
  @Test
  @Tag("JOB-002")
  void runsNothingForMissingLibrariesAndNothingWithoutWork() {
    OTHERS.stubFor(get(urlMatching("/mirror/central/.*")).willReturn(aResponse().withStatus(404)));
    awaitMoreClaims();
    OTHERS.verify(0, putRequestedFor(urlMatching(".*/result")));

    UUID id = offerBuild("\"com.example:unknown:1.0\"");

    awaitReport(id, "LIBRARY_MISSING");
    OTHERS.verify(
        putRequestedFor(urlEqualTo(result(id)))
            .withRequestBody(
                matchingJsonPath("$.missingLibraries[0]", equalTo("com.example:unknown:1.0"))));
  }

  @Test
  @Tag("JOB-003")
  @Tag("JOB-004")
  @Tag("RES-001")
  void sendsTheVerdictAgainUntilTheFactoryHasItAndThenNoMore() {
    OTHERS.stubFor(
        put(urlMatching(".*/result"))
            .inScenario("factory down once")
            .whenScenarioStateIs(Scenario.STARTED)
            .willReturn(aResponse().withStatus(500))
            .willSetStateTo("up"));
    UUID id = offerBuild("");

    await()
        .atMost(Duration.ofMinutes(2))
        .untilAsserted(() -> OTHERS.verify(2, putRequestedFor(urlEqualTo(result(id)))));
    awaitMoreClaims();

    OTHERS.verify(2, putRequestedFor(urlEqualTo(result(id))));
  }

  @Test
  @Tag("RES-002")
  @Tag("EXT-006")
  void dropsTheVerdictThatTheFactoryNoLongerWaitsFor() {
    OTHERS.stubFor(put(urlMatching(".*/result")).willReturn(aResponse().withStatus(404)));
    UUID id = offerBuild("");

    awaitReport(id, "PASSED");
    awaitMoreClaims();

    OTHERS.verify(1, putRequestedFor(urlEqualTo(result(id))));
  }

  @Test
  @Tag("EXT-006")
  @Tag("OBS-002")
  void keepsAskingWhenTheFactoryFails() {
    OTHERS.stubFor(post(CLAIMS).willReturn(aResponse().withStatus(503)));

    awaitMoreClaims();

    assertThatExceptionOfType(SandboxUnavailableException.class)
        .isThrownBy(() -> queue.claim(List.of(), 1));
    assertThat(meters.get("http.client.requests").tag("outcome", "SERVER_ERROR").timers())
        .isNotEmpty();
  }

  @Test
  @Tag("EXT-008")
  void refusesAnswersThatAreNotBuilds() {
    OTHERS.stubFor(post(CLAIMS).willReturn(okJson("{\"buildId\":")));
    awaitMoreClaims();
    assertThatExceptionOfType(SandboxUnavailableException.class)
        .isThrownBy(() -> queue.claim(List.of(), 1));

    OTHERS.stubFor(
        post(CLAIMS)
            .willReturn(
                okJson(
                    "{\"buildId\":\""
                        + UUID.randomUUID()
                        + "\",\"files\":[{\"path\":\"../out\",\"text\":\"\"}]}")));
    assertThatExceptionOfType(SandboxUnavailableException.class)
        .isThrownBy(() -> queue.claim(List.of(), 1));
    OTHERS.verify(0, putRequestedFor(urlMatching(".*/result")));
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  void givesUpCallsThatTakeTooLong() {
    OTHERS.stubFor(post(CLAIMS).willReturn(aResponse().withFixedDelay(10_000)));
    OTHERS.stubFor(get(urlMatching("/mirror/.*")).willReturn(aResponse().withFixedDelay(10_000)));
    List<Library> libraries = List.of(Library.parse("a.b:c:1"));
    long started = System.nanoTime();

    assertThatExceptionOfType(SandboxUnavailableException.class)
        .isThrownBy(() -> queue.claim(List.of(), 1));
    assertThatExceptionOfType(SandboxUnavailableException.class)
        .isThrownBy(() -> mirror.missing(libraries));

    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(8));
  }

  @Test
  @Tag("OBS-004")
  void carriesItsTraceToTheFactory() {
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() ->
            OTHERS.verify(
                postRequestedFor(urlEqualTo(CLAIMS))
                    .withHeader("traceparent", matching("00-[0-9a-f]{32}-[0-9a-f]{16}-.*"))));
  }

  @Test
  @Tag("OBS-006")
  @Tag("OBS-007")
  void logsStructuredLinesWithoutItsSecretOrToken(CapturedOutput output) {
    UUID id = offerBuild("");
    awaitReport(id, "PASSED");
    await().atMost(Duration.ofSeconds(20)).until(() -> output.getOut().contains("build ended"));

    String line =
        output.getOut().lines().filter(text -> text.contains("build ended")).findFirst().get();

    assertThat(line)
        .contains("\"@timestamp\"", "\"log\":{\"level\":\"INFO\"", "\"sandbox-runner\"")
        .contains(id.toString());
    assertThat(output.getAll()).doesNotContain(SECRET, TOKEN);
  }

  /** A redirect keeps the method and the body, so following it would hand the verdict on. */
  @Test
  @Tag("INPUT-11")
  void followsNoRedirectToAnotherServer() {
    OTHERS.stubFor(
        post(CLAIMS)
            .willReturn(
                aResponse()
                    .withStatus(307)
                    .withHeader("Location", ELSEWHERE.baseUrl() + "/v1/internal/sandbox/claims")));

    UUID build = UUID.randomUUID();
    OTHERS.stubFor(
        put(urlMatching(".*/result"))
            .willReturn(
                aResponse()
                    .withStatus(307)
                    .withHeader("Location", ELSEWHERE.baseUrl() + "/v1/internal/sandbox/result")));

    assertThatExceptionOfType(SandboxUnavailableException.class)
        .isThrownBy(() -> queue.claim(List.of(), 1));
    // A verdict that went nowhere is not delivered, so it is sent again.
    assertThatExceptionOfType(SandboxUnavailableException.class)
        .isThrownBy(() -> queue.report(build, BuildVerdict.passed("log")));

    ELSEWHERE.verify(0, anyRequestedFor(anyUrl()));
  }

  /** Only health is exposed, with its probes: nothing that shows the settings or the memory. */
  @Test
  @Tag("CONFIG-01")
  void exposesOnlyHealth() throws IOException, InterruptedException {
    assertThat(actuator("/actuator/health").statusCode()).isEqualTo(200);
    assertThat(actuator("/actuator/health/liveness").statusCode()).isEqualTo(200);
    for (String path :
        List.of(
            "/actuator/env",
            "/actuator/configprops",
            "/actuator/metrics",
            "/actuator/heapdump",
            "/actuator/threaddump",
            "/actuator/loggers")) {
      assertThat(actuator(path).statusCode()).as(path).isEqualTo(404);
    }
  }

  private HttpResponse<String> actuator(String path) throws IOException, InterruptedException {
    try (HttpClient client = HttpClient.newHttpClient()) {
      URI uri = URI.create("http://localhost:" + port + path);
      return client.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString());
    }
  }

  /** The service is ready only when the engine and the mirror answer. */
  @Test
  @Tag("START-004")
  @Tag("OBS-008")
  void isReadyOnlyWhenTheEngineAndTheMirrorAnswer() throws IOException, InterruptedException {
    assertThat(readiness().statusCode()).isEqualTo(200);

    OTHERS.stubFor(
        get(urlEqualTo("/mirror/"))
            .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

    assertThat(readiness().statusCode()).isEqualTo(503);
  }
}
