package com.kbi.etl.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.EngineResult;
import com.kbi.etl.application.model.result.StepContext;
import com.kbi.etl.application.model.result.StepResult;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.application.service.lakehouse.TransformRunner;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.application.service.ports.LoadPorts;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Layer;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunProgress;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.RunTrigger;
import com.kbi.etl.domain.model.TableName;
import com.kbi.etl.support.EventTest;
import com.kbi.etl.support.Lake;
import com.kbi.etl.support.SparkContainer;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

@TestPropertySource(
    properties = {
      "etl.features.lakehouse=true",
      "etl.features.orchestrator=true",
      "etl.lakehouse.archive-interval=500ms",
      "etl.lakehouse.engines.shipments=spark",
      "etl.orchestrator.retry-delay=10ms"
    })
@DisplayName("PRD-021: the lakehouse")
class LakehouseIT extends EventTest {

  private static final Lake LAKE = Lake.shared();

  @TempDir(cleanup = CleanupMode.NEVER)
  static Path work;

  @Autowired private LakehousePorts ports;
  @Autowired private LoadPorts inputs;
  @Autowired private TopicContract contract;
  @Autowired private List<TransformEngine> engines;

  @DynamicPropertySource
  static void lakehouse(DynamicPropertyRegistry registry) {
    LAKE.register(registry);
    SparkContainer.shared().register(registry);
    registry.add("etl.lakehouse.work-directory", work::toString);
  }

  private TransformEngine engine(String name) {
    return engines.stream().filter(engine -> engine.name().equals(name)).findFirst().orElseThrow();
  }

  /** The rows of a table, which the query calls {@code t}. */
  private List<List<String>> rows(Layer layer, String name, String sql) {
    TableSnapshot table = ports.tables().find(new TableName(layer, name)).orElseThrow();
    EngineResult result =
        engine("transform-worker")
            .run(
                new EngineJob(
                    List.of(
                        new EngineJob.Table(
                            "t",
                            table.columns(),
                            table.files().stream().map(DataFile::path).toList())),
                    List.of(),
                    List.of(new EngineJob.Query("rows", sql)),
                    "select 1 as nothing where false",
                    "nothing"));
    return Objects.requireNonNull(result.lists().get("rows"));
  }

  private void archived(String source, int events) {
    await()
        .atMost(Duration.ofSeconds(60))
        .pollInterval(Duration.ofMillis(200))
        .until(
            () ->
                ports.tables().find(new TableName(Layer.BRONZE, "orders")).stream()
                    .flatMap(table -> table.files().stream())
                    .filter(file -> source.equals(file.partition().get("source")))
                    .mapToLong(DataFile::records)
                    .sum(),
            count -> count == events);
  }

  private String orders(int events) throws Exception {
    String source = sender("WEBHOOK", "orders", "orderingKey", "\"orderId\"");
    for (int i = 0; i < events; i++) {
      webhook(
              source,
              SIGNING_KEY,
              Instant.now(),
              unique("id"),
              order(source + "-" + i / 2, i % 2 == 0 ? "PLACED" : "PAID"))
          .andExpect(status().isAccepted());
    }
    return source;
  }

  private JsonNode transformed(String dataset) throws Exception {
    String job = "transform-" + dataset;
    putJson(
            admin(),
            "/v1/jobs/" + job,
            "{\"version\":0,\"kind\":\"TRANSFORM\",\"options\":{\"dataset\":\""
                + dataset
                + "\"},\"enabled\":true}")
        .andExpect(result ->
            // The second time it is there already.
            assertThat(result.getResponse().getStatus()).isIn(200, 409));
    String id =
        body(postJson(operator(), "/v1/jobs/" + job + "/runs", "{}")
                .andExpect(status().isCreated())
                .andReturn())
            .get("id")
            .asString();
    await()
        .atMost(Duration.ofMinutes(2))
        .pollInterval(Duration.ofMillis(200))
        .untilAsserted(() ->
            getPath(reader(), "/v1/runs/" + id).andExpect(jsonPath("$.run.finishedAt").exists()));
    return body(getPath(reader(), "/v1/runs/" + id).andReturn()).get("run");
  }

  @Test
  @DisplayName("AC-001: every event is in the lake under its source and date, also a broken one")
  void archivesEvents() throws Exception {
    String source = orders(20);
    webhook(source, SIGNING_KEY, Instant.now(), unique("id"), "{\"orderId\":7}")
        .andExpect(status().isAccepted());

    archived(source, 21);

    String day = LocalDate.now(ZoneOffset.UTC).toString();
    assertThat(LAKE.keys("bronze/orders/source=" + source + "/"))
        .isNotEmpty()
        .allMatch(key -> key.contains("/date=" + day + "/"));
    assertThat(
            rows(
                Layer.BRONZE,
                "orders",
                "select count(*), count(violation), count(distinct (origin, position)) from t"
                    + " where contains(_file, '"
                    + source
                    + "')"))
        .containsExactly(List.of("21", "1", "21"));
  }

  @Test
  @DisplayName("AC-004: the worker and Spark make the same tables of the same records")
  void makesSameTablesWithEachEngine() throws Exception {
    archived(orders(10), 10);
    String silver = "select * exclude (_file) from t order by orderId";
    String gold = "select * exclude (_file) from t order by all";
    Map<String, List<List<List<String>>>> made = new HashMap<>();
    for (String name : List.of("transform-worker", "spark")) {
      LAKE.clear("silver/orders/");
      LAKE.clear("gold/order-totals/");
      TransformRunner runner =
          new TransformRunner(
              ports,
              inputs,
              contract,
              dataset -> engine(name),
              new TransformRunner.Settings(3, Duration.ofDays(8), false, Clock.systemUTC()));
      run(runner, "orders");
      made.put(
          name,
          List.of(rows(Layer.SILVER, "orders", silver), rows(Layer.GOLD, "order-totals", gold)));
      // Again, now with rows that are there already.
      run(runner, "orders");
      assertThat(rows(Layer.SILVER, "orders", silver)).isEqualTo(made.get(name).getFirst());
    }
    assertThat(made.get("spark")).isEqualTo(made.get("transform-worker"));
    assertThat(Objects.requireNonNull(made.get("spark")).getFirst()).hasSizeGreaterThanOrEqualTo(5);
  }

  private static void run(TransformRunner runner, String dataset) {
    JobDefinition job =
        new JobDefinition(
            new JobName("transform-" + dataset),
            1,
            JobKind.TRANSFORM,
            null,
            List.of(),
            Map.of("dataset", dataset),
            true);
    Run run =
        new Run(
            UUID.randomUUID(),
            job.name(),
            1,
            RunTrigger.OPERATOR,
            null,
            RunState.RUNNING,
            RunProgress.NONE,
            null,
            Instant.now(),
            Instant.now(),
            null);
    StepResult result = runner.run(new StepContext(job, run, 1, null));
    while (!result.last()) {
      run = run.with(run.progress().committed(result.checkpoint()));
      result = runner.run(new StepContext(job, run, 1, null));
    }
  }

  @Test
  @DisplayName("FR-006, FR-008: jobs of both engines start the same way, and a table is restored")
  void runsJobsAndRestores() throws Exception {
    kafka.send(
        "etl.raw-shipments.v1",
        "s-1",
        "{\"shipmentId\":\"s-1\",\"orderId\":\"o-1\",\"state\":\"DELIVERED\","
            + "\"occurredAt\":\"2026-12-26T09:30:00Z\"}",
        Instant.now(),
        Map.of("source", "acme"));
    await()
        .atMost(Duration.ofSeconds(60))
        .until(
            () -> ports.tables().find(new TableName(Layer.BRONZE, "shipments")),
            Optional::isPresent);
    assertThat(transformed("shipments").get("state").asString()).isEqualTo("COMPLETED");
    archived(orders(2), 2);
    assertThat(transformed("orders").get("state").asString()).isEqualTo("COMPLETED");

    getPath(reader(), "/v1/tables/gold")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[?(@.name == 'shipment-states')].rows").value(1))
        .andExpect(jsonPath("$.items[?(@.name == 'order-totals')].owner").value("@khoatx95"));
    JsonNode versions =
        body(getPath(reader(), "/v1/tables/silver/orders/versions?limit=1").andReturn());
    assertThat(versions.get("items").get(0).get("operation").asString()).isEqualTo("MERGE");

    postJson(reader(), "/v1/tables/silver/orders/restores", "{\"version\":0}")
        .andExpect(status().isForbidden());
    archived(orders(2), 2);
    transformed("orders");
    postJson(operator(), "/v1/tables/silver/orders/restores", "{\"version\":0}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("orders"));
    postJson(operator(), "/v1/tables/silver/orders/restores", "{\"version\":99999}")
        .andExpect(status().isNotFound());
    getPath(reader(), "/v1/tables/silver/unknown/versions").andExpect(status().isNotFound());
    getPath(reader(), "/v1/tables/bronze").andExpect(status().isBadRequest());
    assertThat(
            body(getPath(admin(), "/v1/audit-events?limit=1").andReturn())
                .get("items")
                .get(0)
                .get("action")
                .asString())
        .isEqualTo("TABLE_RESTORED");
  }

  @Test
  @DisplayName("Spark takes jobs only from who knows the password")
  void refusesUnknownCallers() throws Exception {
    SparkContainer spark = SparkContainer.shared();
    assertThat(spark.status("POST", "/jobs", null)).isEqualTo(401);
    assertThat(spark.status("POST", "/jobs", "wrong")).isEqualTo(401);
  }
}
