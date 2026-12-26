package com.kbi.etl.adapter.in.spark;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.spark.sql.SparkSession;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("PRD-021 FR-006: jobs of Spark over HTTP")
class JobHandlerTest {

  @TempDir static Path lake;

  private static SparkSession spark;
  private static HttpServer server;

  @BeforeAll
  static void start() throws IOException {
    spark =
        SparkSession.builder()
            .master("local[2]")
            .config("spark.ui.enabled", false)
            .config("spark.driver.host", "127.0.0.1")
            .config("spark.sql.session.timeZone", "UTC")
            .config("spark.sql.shuffle.partitions", 2)
            .config("spark.sql.warehouse.dir", lake.resolve("warehouse").toString())
            .getOrCreate();
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/jobs", new JobHandler(new SparkJobs(spark, "file://" + lake + "/"), "secret"));
    server.start();
  }

  @AfterAll
  static void stop() {
    server.stop(0);
    spark.stop();
  }

  private static HttpResponse<String> send(String method, String password, String body)
      throws IOException, InterruptedException {
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client.send(
          HttpRequest.newBuilder(
                  URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/jobs"))
              .header("Authorization", "Bearer " + password)
              .method(method, HttpRequest.BodyPublishers.ofString(body))
              .build(),
          HttpResponse.BodyHandlers.ofString());
    }
  }

  private static JsonNode run(String body) throws IOException, InterruptedException {
    HttpResponse<String> answer = send("POST", "secret", body);
    assertThat(answer.statusCode()).as(answer.body()).isEqualTo(200);
    return new ObjectMapper().readTree(answer.body());
  }

  @Test
  @DisplayName("A job reads files, lists results and reports the files that it wrote")
  void runsJob() throws Exception {
    JsonNode first =
        run(
            """
            {"tables":[],"steps":[{"name":"numbers","sql":"select id from range(10)"}],"lists":[],
             "outputs":[{"sql":"select id, id % 2 = 0 as even from numbers","folder":"t/a"}]}\
            """);
    long records = 0;
    for (JsonNode file : first.get("files")) {
      records += file.get("records").asLong();
      assertThat(Files.size(lake.resolve(file.get("path").asText())))
          .isEqualTo(file.get("bytes").asLong());
    }
    assertThat(records).isEqualTo(10);

    String path = first.get("files").get(0).get("path").asText();
    JsonNode second =
        run(
            """
            {"tables":[{"name":"t","files":["%s"],"columns":[{"name":"id","type":"BIGINT"},
              {"name":"later","type":"STRING"}]},
             {"name":"empty","files":[],"columns":[{"name":"id","type":"BIGINT"}]}],
             "steps":[],
             "lists":[{"name":"seen","sql":"select distinct _file, later from t"},
              {"name":"none","sql":"select * from empty"}],
             "outputs":[{"sql":"select id from t where false","folder":"t/b"}]}\
            """
                .formatted(path));

    assertThat(second.get("lists").get("seen")).hasToString("[[\"" + path + "\",\"null\"]]");
    assertThat(second.get("lists").get("none")).isEmpty();
    assertThat(second.get("files")).isEmpty();
  }

  @Test
  @DisplayName("Requests without the password, with another method or with no job are refused")
  void refusesOthers() throws Exception {
    assertThat(send("POST", "wrong", "{}").statusCode()).isEqualTo(401);
    assertThat(send("GET", "secret", "").statusCode()).isEqualTo(405);
    assertThat(send("POST", "secret", "no JSON").statusCode()).isEqualTo(400);
    assertThat(send("POST", "secret", "{\"tables\":[]}").statusCode()).isEqualTo(400);
    assertThat(send("POST", "secret", "x".repeat(16 * 1024 * 1024 + 1)).statusCode())
        .isEqualTo(413);
  }

  @Test
  @DisplayName("A job without an output only answers")
  void answersQuestion() throws Exception {
    JsonNode answer =
        run(
            """
            {"tables":[],"steps":[],"lists":[{"name":"n","sql":"select count(*) from range(3)"}],
             "outputs":[]}\
            """);

    assertThat(answer.at("/lists/n/0/0").asText()).isEqualTo("3");
    assertThat(answer.get("files")).isEmpty();
  }

  @Test
  @DisplayName("A failed job says what kind of failure it was, and nothing of the data")
  void hidesData() throws Exception {
    HttpResponse<String> answer =
        send(
            "POST",
            "secret",
            """
            {"tables":[],"steps":[],"lists":[],
             "outputs":[{"sql":"select secret_name from nowhere","folder":"t/c"}]}\
            """);

    assertThat(answer.statusCode()).isEqualTo(500);
    assertThat(answer.body()).contains("AnalysisException").doesNotContain("secret_name");
  }
}
