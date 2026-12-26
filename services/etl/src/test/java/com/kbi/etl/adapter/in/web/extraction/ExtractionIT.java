package com.kbi.etl.adapter.in.web.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.application.service.ports.RunPorts;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.support.ApiTest;
import com.kbi.etl.support.Lake;
import com.kbi.etl.support.StubSource;
import com.kbi.etl.support.StubSource.Call;
import com.kbi.etl.support.StubSource.Reply;
import com.kbi.etl.support.VaultServer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/** The batch extractor from an API over HTTPS to the lake (PRD-017). */
@TestPropertySource(
    properties = {
      "etl.features.batch-extraction=true",
      "etl.sources.allowed-hosts=localhost,api.example.com",
      "etl.extraction.retry-delay=10ms",
      "etl.extraction.ssl-bundle=stub"
    })
class ExtractionIT extends ApiTest {

  private static final Lake LAKE = Lake.shared();
  private static final String ANY = "{\"type\":\"object\"}";

  /**
   * NFR-001 is measured with ETL_IT_RECORDS=1000000 and ETL_IT_CHUNK=32MB and only the test {@link
   * #extractsLargeSourceCompletely}; the others expect small chunks.
   */
  private static final int RECORDS =
      Integer.parseInt(Objects.requireNonNullElse(System.getenv("ETL_IT_RECORDS"), "20000"));

  @Autowired private RunPorts orchestrator;

  @DynamicPropertySource
  static void lake(DynamicPropertyRegistry registry) {
    LAKE.register(registry);
    registry.add("spring.ssl.bundle.pem.stub.truststore.certificate", StubSource::certificate);
    registry.add(
        "etl.extraction.chunk-size",
        () -> Objects.requireNonNullElse(System.getenv("ETL_IT_CHUNK"), "2MB"));
  }

  private String source(String endpoint, String schema, String... options) throws Exception {
    return typedSource("REST_API", endpoint, schema, null, options);
  }

  private String typedSource(
      String type, String endpoint, String schema, @Nullable String credential, String... options)
      throws Exception {
    Map<String, String> all = new HashMap<>(Map.of("rate.per-minute", "60000"));
    for (int i = 0; i < options.length; i += 2) {
      all.put(options[i], options[i + 1]);
    }
    String name =
        registered(
            "stub",
            "type",
            "\"" + type + "\"",
            "endpoint",
            "\"" + endpoint + "\"",
            "schedule",
            "null",
            "credentialPath",
            credential == null ? "null" : "\"" + credential + "\"",
            "options",
            json.writeValueAsString(all));
    putJson(admin(), "/v1/sources/" + name + "/schema", schema).andExpect(status().isOk());
    return name;
  }

  private JsonNode ended(String source, String body) throws Exception {
    String id =
        body(postJson(operator(), "/v1/jobs/extract-" + source + "/runs", body)
                .andExpect(status().isCreated())
                .andReturn())
            .get("id")
            .asString();
    await()
        .atMost(Duration.ofMinutes(30))
        .pollInterval(Duration.ofMillis(100))
        .untilAsserted(() ->
            getPath(reader(), "/v1/runs/" + id).andExpect(jsonPath("$.run.finishedAt").exists()));
    return body(getPath(reader(), "/v1/runs/" + id).andReturn()).get("run");
  }

  private JsonNode extracted(String source, String body) throws Exception {
    JsonNode run = ended(source, body);
    assertThat(run.get("state").asString()).as(run.toString()).isEqualTo("COMPLETED");
    return json.readTree(LAKE.read(folder(source, run.get("id").asString()) + "_manifest.json"));
  }

  private JsonNode extracted(String source) throws Exception {
    return extracted(source, "{}");
  }

  private static String folder(String source, String run) {
    String key =
        LAKE.keys("raw/source=" + source + "/").stream()
            .filter(found -> found.contains("run_id=" + run))
            .findFirst()
            .orElseThrow();
    return key.substring(0, key.lastIndexOf('/') + 1);
  }

  /** The records of the parts that the manifest names, after a check of each part. */
  private List<String> stored(JsonNode manifest, String kind) {
    String folder = folder(manifest.get("source").asString(), manifest.get("runId").asString());
    List<String> records = new ArrayList<>();
    for (JsonNode part : manifest.get(kind)) {
      String key = folder + part.get("name").asString();
      byte[] content = LAKE.read(key);
      assertThat(content).hasSize(part.get("bytes").asInt());
      assertThat(sha256(content)).isEqualTo(part.get("sha256").asString());
      List<String> lines = LAKE.lines(key);
      assertThat(lines).hasSize(part.get("records").asInt());
      records.addAll(lines);
    }
    return records;
  }

  private static String sha256(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String record(int id, int changed) {
    return "{\"id\":%d,\"changed\":%d,\"text\":\"%s\"}".formatted(id, changed, "x".repeat(970));
  }

  private static String list(IntStream ids) {
    return ids.mapToObj(id -> record(id, id)).collect(Collectors.joining(",", "[", "]"));
  }

  private static Reply offsets(Call call, int total) {
    int offset = Integer.parseInt(call.parameter("offset").orElse("0"));
    int limit = Integer.parseInt(call.parameter("limit").orElseThrow());
    return Reply.json(list(IntStream.range(offset, Math.min(total, offset + limit))));
  }

  @Test
  @DisplayName("AC-001: a large REST source is extracted completely, in parts of limited size")
  void extractsLargeSourceCompletely() throws Exception {
    try (StubSource stub = new StubSource(call -> offsets(call, RECORDS))) {
      String source =
          source(
              stub.url("/records"),
              ANY,
              "pagination",
              "offset",
              "page.size",
              "1000",
              "page.size-param",
              "limit");
      final long started = System.nanoTime();
      JsonNode manifest = extracted(source);
      final Duration took = Duration.ofNanos(System.nanoTime() - started);

      assertThat(manifest.get("records").asInt()).isEqualTo(RECORDS);
      assertThat(manifest.get("parts").size()).isGreaterThan(1);
      for (JsonNode part : manifest.get("parts")) {
        assertThat(part.get("name").asString()).matches("part-[0-9]{4,}\\.jsonl\\.gz");
        assertThat(part.get("bytes").asInt()).isLessThanOrEqualTo(128 * 1024 * 1024);
      }
      if (RECORDS <= 20_000) {
        assertThat(stored(manifest, "parts"))
            .containsExactlyElementsOf(
                IntStream.range(0, RECORDS).mapToObj(id -> record(id, id)).toList());
      }
      assertThat(took).isLessThan(Duration.ofMinutes(30));
      LoggerFactory.getLogger(ExtractionIT.class)
          .info("{} records in {} seconds", RECORDS, took.toSeconds());
      String run = manifest.get("runId").asString();
      assertThat(LAKE.keys("work/run_id=" + run)).isEmpty();
    }
  }

  @Test
  @DisplayName("AC-001: a GraphQL source is extracted completely")
  void extractsGraphqlSource() throws Exception {
    try (StubSource stub =
        new StubSource(call -> {
          JsonNode variables = json.readTree(call.body()).get("variables");
          int after = Integer.parseInt(variables.path("after").asString("0"));
          String next = after + 100 < 500 ? "\"" + (after + 100) + "\"" : "null";
          return Reply.json(
              "{\"data\":{\"issues\":{\"nodes\":"
                  + list(IntStream.range(after, after + 100))
                  + ",\"end\":"
                  + next
                  + "}}}");
        })) {
      String source =
          typedSource(
              "GRAPHQL_API",
              stub.url("/graphql"),
              ANY,
              null,
              "graphql.query",
              "query($after: String) { issues(after: $after) { nodes { id } end } }",
              "pagination",
              "cursor",
              "next.field",
              "/data/issues/end",
              "next.param",
              "after",
              "records.field",
              "/data/issues/nodes");
      JsonNode manifest = extracted(source);
      assertThat(stored(manifest, "parts")).hasSize(500).doesNotHaveDuplicates();
      assertThat(stub.calls()).hasSize(5).allMatch(call -> call.method().equals("POST"));
    }
  }

  @Test
  @DisplayName("AC-002: a second run after 10 changes extracts those 10 records")
  @Tag("EXT-001")
  void extractsOnlyChanges() throws Exception {
    Map<Integer, Integer> changed = new ConcurrentSkipListMap<>();
    IntStream.range(0, 100).forEach(id -> changed.put(id, Math.min(id, 98)));
    try (StubSource stub =
        new StubSource(call -> {
          // As most APIs do, "since" includes records of exactly that moment.
          int since = Integer.parseInt(call.parameter("since").orElse("0"));
          return Reply.json(
              changed.entrySet().stream()
                  .filter(entry -> entry.getValue() >= since)
                  .map(entry -> record(entry.getKey(), entry.getValue()))
                  .collect(Collectors.joining(",", "[", "]")));
        })) {
      String source =
          source(stub.url("/r"), ANY, "changes.field", "/changed", "changes.param", "since");
      assertThat(extracted(source).get("records").asInt()).isEqualTo(100);

      // One of them changes in the last moment that the first run saw.
      changed.put(200, 98);
      IntStream.range(0, 9).forEach(id -> changed.put(id, 100 + id));
      JsonNode second = extracted(source);
      assertThat(second.get("records").asInt()).isEqualTo(10);
      assertThat(second.get("cursorFrom").asString()).isEqualTo("98");
      assertThat(second.get("cursorTo").asString()).isEqualTo("108");
      assertThat(extracted(source).get("records").asInt()).isZero();
      assertThat(stub.calls().getLast().parameter("since")).contains("108");
    }
  }

  @Test
  @DisplayName("AC-003: killed before the manifest, the run stores every record after a restart")
  void losesNothingWhenKilled() throws Exception {
    AtomicBoolean broken = new AtomicBoolean(true);
    try (StubSource stub =
        new StubSource(call ->
            broken.get() && call.parameter("offset").orElse("0").equals("4000")
                ? Reply.status(500)
                : offsets(call, 5000))) {
      String source =
          source(
              stub.url("/records"),
              ANY,
              "pagination",
              "offset",
              "page.size",
              "500",
              "page.size-param",
              "limit",
              "changes.field",
              "/changed");
      JsonNode run = ended(source, "{}");
      assertThat(run.get("state").asString()).isEqualTo("FAILED");
      assertThat(run.get("failure").asString()).isEqualTo("The source answers 500");
      assertThat(orchestrator.cursors().find(new JobName("extract-" + source))).isEmpty();
      String id = run.get("id").asString();
      String folder = folder(source, id);
      assertThat(LAKE.keys(folder)).isNotEmpty().noneMatch(key -> key.endsWith("_manifest.json"));

      broken.set(false);
      int before = stub.calls().size();
      postJson(operator(), "/v1/runs/" + id + "/restart", "").andExpect(status().isOk());
      await()
          .atMost(Duration.ofSeconds(30))
          .untilAsserted(() ->
              getPath(reader(), "/v1/runs/" + id)
                  .andExpect(jsonPath("$.run.state").value("COMPLETED")));
      JsonNode manifest = json.readTree(LAKE.read(folder + "_manifest.json"));
      assertThat(stored(manifest, "parts")).hasSize(5000).doesNotHaveDuplicates();
      // Committed chunks are not read again.
      assertThat(stub.calls().size() - before).isLessThanOrEqualTo(6);
      assertThat(orchestrator.cursors().find(new JobName("extract-" + source))).isPresent();
    }
  }

  @Test
  @DisplayName("AC-004: 3 invalid records in 100 land in the rejected part")
  void rejectsInvalidRecords() throws Exception {
    String records =
        IntStream.range(0, 100)
            .mapToObj(id -> id % 40 == 7 ? "{\"id\":\"secret-" + id + "\"}" : "{\"id\":" + id + "}")
            .collect(Collectors.joining(",", "[", "]"));
    try (StubSource stub = new StubSource(call -> Reply.json(records))) {
      String source =
          source(
              stub.url("/r"),
              "{\"type\":\"object\",\"required\":[\"id\"],"
                  + "\"properties\":{\"id\":{\"type\":\"integer\"}}}");
      JsonNode manifest = extracted(source);
      assertThat(manifest.get("records").asInt()).isEqualTo(97);
      assertThat(manifest.get("rejectedRecords").asInt()).isEqualTo(3);
      assertThat(stored(manifest, "parts")).hasSize(97);
      assertThat(stored(manifest, "rejected"))
          .hasSize(3)
          .contains("{\"violations\":[\"type at /id\"],\"record\":{\"id\":\"secret-7\"}}");
    }
  }

  @Test
  @DisplayName("AC-005: a source that asks for a pause receives no request during it")
  void waitsWhenTheSourceAsks() throws Exception {
    AtomicInteger asked = new AtomicInteger();
    try (StubSource stub =
        new StubSource(call ->
            asked.incrementAndGet() == 1
                ? Reply.status(429, "Retry-After", "2")
                : Reply.json("[{\"id\":1}]"))) {
      assertThat(extracted(source(stub.url("/r"), ANY)).get("records").asInt()).isEqualTo(1);
      List<Call> calls = stub.calls();
      assertThat(calls).hasSize(2);
      assertThat(Duration.ofNanos(calls.get(1).at() - calls.get(0).at()))
          .isBetween(Duration.ofMillis(1900), Duration.ofSeconds(10));
    }
  }

  @Test
  @DisplayName("AC-006: a failed partition restarts without reading the completed ones again")
  void restartsOnlyTheFailedPartition() throws Exception {
    AtomicInteger failures = new AtomicInteger(3);
    try (StubSource stub =
        new StubSource(call -> {
          int shard = Integer.parseInt(call.parameter("shard").orElseThrow());
          return shard == 2 && failures.getAndDecrement() > 0
              ? Reply.status(500)
              : Reply.json(list(IntStream.range(shard * 10, shard * 10 + 10)));
        })) {
      String source =
          source(stub.url("/r"), ANY, "partitions.param", "shard", "partitions.values", "0,1,2,3");
      JsonNode manifest = extracted(source);
      assertThat(stored(manifest, "parts")).hasSize(40).doesNotHaveDuplicates();
      Map<String, Long> calls =
          stub.calls().stream()
              .collect(
                  Collectors.groupingBy(
                      call -> call.parameter("shard").orElseThrow(), Collectors.counting()));
      assertThat(calls).isEqualTo(Map.of("0", 1L, "1", 1L, "2", 4L, "3", 1L));
    }
  }

  @Test
  @DisplayName("AC-007: a stored issue has no author, and mentions and addresses are masked")
  void storesNoPersonalData() throws Exception {
    String issue =
        """
        {"number":%s,"title":"Crash seen by @octocat","body":"Ask jane@example.com or @hubot",
          "user":{"login":"octocat","id":1},"assignees":[{"login":"hubot"}],
          "comments":[{"user":{"login":"jane"},"body":"@jane: 1.10 is fine"}],"score":1.10}
        """;
    String answer = "[" + issue.formatted("1") + "," + issue.formatted("\"wrong\"") + "]";
    try (StubSource stub = new StubSource(call -> Reply.json(answer))) {
      String source =
          source(
              stub.url("/issues"),
              "{\"type\":\"object\",\"properties\":{\"number\":{\"type\":\"integer\"}}}",
              "personal.fields",
              "/user,/assignees,/comments/*/user",
              "masked.fields",
              "/title,/body,/comments/*/body");
      JsonNode manifest = extracted(source);
      String kept =
          "\"title\":\"Crash seen by [mention]\",\"body\":\"Ask [email] or [mention]\","
              + "\"comments\":[{\"body\":\"[mention]: 1.10 is fine\"}],\"score\":1.10}";
      assertThat(stored(manifest, "parts")).containsExactly("{\"number\":1," + kept);
      assertThat(stored(manifest, "rejected"))
          .containsExactly(
              "{\"violations\":[\"type at /number\"],\"record\":{\"number\":\"wrong\","
                  + kept
                  + "}");
    }
  }

  @Test
  void followsLinksOnTheSameHostOnly() throws Exception {
    AtomicReference<String> next = new AtomicReference<>("");
    try (StubSource stub =
        new StubSource(call -> {
          int page = Integer.parseInt(call.parameter("page").orElse("1"));
          Reply reply = Reply.json(list(IntStream.range(page * 10, page * 10 + 10)));
          return page == 3
              ? reply
              : new Reply(
                  200,
                  reply.body(),
                  Map.of(
                      "Link",
                      "<https://localhost/first>; rel=\"first\", <"
                          + next.get().formatted(page + 1)
                          + ">; rel=\"next\""));
        })) {
      next.set(stub.url("/issues?page=%d"));
      String source = source(stub.url("/issues?state=all"), ANY, "pagination", "link");
      assertThat(stored(extracted(source), "parts")).hasSize(30).doesNotHaveDuplicates();
      assertThat(stub.calls().getFirst().uri()).hasToString("/issues?state=all");

      next.set("https://api.example.com/issues?page=%d");
      JsonNode run = ended(source, "{}");
      assertThat(run.get("failure").asString()).isEqualTo("The next page is on another host");
    }
  }

  @Test
  void signsInWithEveryScheme() throws Exception {
    String path = "etl/sources/" + unique("signed");
    VaultServer.shared()
        .put(path, "token=t-1", "key=k-1", "client_id=client", "client_secret=pw-1");
    AtomicInteger grants = new AtomicInteger();
    try (StubSource stub =
        new StubSource(call -> {
          if (call.uri().getPath().equals("/oauth")) {
            assertThat(call.body()).isEqualTo("grant_type=client_credentials&scope=read");
            return Reply.json(
                "{\"access_token\":\"g-" + grants.incrementAndGet() + "\",\"expires_in\":300}");
          }
          String bearer = call.headers().getOrDefault("Authorization", "");
          boolean known =
              bearer.equals("Bearer t-1")
                  || bearer.equals("Bearer g-2")
                  || "k-1".equals(call.headers().get("X-Key"));
          return known ? Reply.json("[{\"id\":1}]") : Reply.status(401);
        })) {
      for (List<String> options :
          List.of(
              List.of("auth", "bearer"),
              List.of("auth", "header", "auth.header", "X-Key"),
              // The first access token was revoked; the extractor fetches another.
              List.of(
                  "auth", "oauth2", "oauth.endpoint", stub.url("/oauth"), "oauth.scope", "read"))) {
        String source =
            typedSource("REST_API", stub.url("/r"), ANY, path, options.toArray(String[]::new));
        assertThat(extracted(source).get("records").asInt()).isEqualTo(1);
      }
      assertThat(grants).hasValue(2);
    }
  }

  @Test
  @Tag("RES-002")
  void explainsWhatCannotBeRead() throws Exception {
    AtomicReference<Reply> reply = new AtomicReference<>(Reply.status(404));
    try (StubSource stub = new StubSource(call -> reply.get())) {
      String source = source(stub.url("/r"), ANY);
      assertThat(ended(source, "{}").get("failure").asString()).isEqualTo("The source answers 404");
      // A refusal is not repeated within a step, and each of the 3 attempts of the step asks once.
      assertThat(stub.calls()).hasSize(3);
      reply.set(Reply.status(302, "Location", "https://api.example.com/"));
      assertThat(ended(source, "{}").get("failure").asString()).isEqualTo("The source answers 302");
      reply.set(Reply.json("<html>"));
      assertThat(ended(source, "{}").get("failure").asString()).isEqualTo("The answer is not JSON");
      reply.set(Reply.json("{}"));
      assertThat(ended(source, "{}").get("failure").asString())
          .isEqualTo("The answer holds no list of records");
      reply.set(Reply.status(429, "Retry-After", "86400"));
      assertThat(ended(source, "{}").get("failure").asString())
          .isEqualTo("The source allows no request for over 10 minutes");
    }
    String unknown = registered("stub", "endpoint", "\"https://localhost:1/r\"");
    assertThat(ended(unknown, "{}").get("failure").asString())
        .isEqualTo("The source has no schema");
  }

  @Test
  @Tag("RES-001")
  @Tag("RES-003")
  @Tag("RES-004")
  void repeatsReadsThatFailBriefly() throws Exception {
    AtomicInteger asked = new AtomicInteger();
    try (StubSource stub =
        new StubSource(
            call -> asked.incrementAndGet() < 3 ? Reply.status(503) : Reply.json("[{\"id\":1}]"))) {
      assertThat(extracted(source(stub.url("/r"), ANY)).get("records").asInt()).isEqualTo(1);
      List<Call> calls = stub.calls();
      assertThat(calls).hasSize(3);
      assertThat(calls.get(1).at() - calls.get(0).at()).isGreaterThan(9_000_000);
      assertThat(calls.get(2).at() - calls.get(1).at()).isGreaterThan(19_000_000);
    }
  }

  @Test
  void backfillsTheDaysThatWereAsked() throws Exception {
    String records =
        IntStream.rangeClosed(1, 30)
            .mapToObj(day -> "{\"id\":%d,\"at\":\"2026-11-%02dT12:00:00Z\"}".formatted(day, day))
            .collect(Collectors.joining(",", "[", "]"));
    try (StubSource stub = new StubSource(call -> Reply.json(records))) {
      String source = source(stub.url("/r"), ANY, "changes.field", "/at", "changes.param", "since");
      JsonNode manifest =
          extracted(source, "{\"backfill\":{\"from\":\"2026-11-10\",\"to\":\"2026-11-12\"}}");
      assertThat(manifest.get("records").asInt()).isEqualTo(3);
      assertThat(manifest.get("trigger").asString()).isEqualTo("BACKFILL");
      assertThat(stub.calls().getFirst().parameter("since")).contains("2026-11-10T00:00:00Z");
      assertThat(orchestrator.cursors().find(new JobName("extract-" + source))).isEmpty();
    }
  }
}
