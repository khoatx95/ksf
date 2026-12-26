package com.kbi.etl.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.adapter.out.messaging.AdminClientAccess;
import com.kbi.etl.adapter.out.messaging.KafkaBacklog;
import com.kbi.etl.adapter.out.persistence.DuckDbEngine;
import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.RuleResult;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.QualityStore;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Layer;
import com.kbi.etl.domain.model.QualityRule.Severity;
import com.kbi.etl.domain.model.TableName;
import com.kbi.etl.support.Lake;
import com.kbi.etl.support.MartWarehouse;
import com.kbi.etl.support.StreamTest;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.RecordsToDelete;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.TopicPartition;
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
      "etl.features.warehouse=true",
      "etl.features.data-quality=true",
      "etl.lakehouse.archive-interval=300ms",
      "etl.orchestrator.retry-delay=10ms",
      "etl.data-quality.delete=true",
      "etl.data-quality.check-interval=300ms",
      "etl.data-quality.expire-interval=500ms",
      "etl.data-quality.erase-interval=200ms",
      "etl.data-quality.search-interval=1s"
    })
@DisplayName("PRD-023: rules, lineage, retention and erasure in the real stores")
class DataCareIT extends StreamTest {

  private static final Lake LAKE = Lake.shared();
  private static final MartWarehouse WAREHOUSE = MartWarehouse.shared();
  private static final String DBT = "etl_dbt";
  private static final List<String> CLICKS =
      List.of("etl.raw-web-clicks.v1", "etl.clean-web-clicks.v1", "etl.raw-web-clicks.v1.dlt");

  @TempDir(cleanup = CleanupMode.NEVER)
  static Path work;

  @Autowired private MeterRegistry meters;
  @Autowired private LakehousePorts lake;
  @Autowired private QualityStore quality;

  @DynamicPropertySource
  static void warehouse(DynamicPropertyRegistry registry) {
    LAKE.register(registry);
    WAREHOUSE.register(registry);
    registry.add("etl.lakehouse.work-directory", work::toString);
  }

  private static String click(String id, String session) {
    return ("{\"id\":\"%s\",\"sessionId\":\"%s\",\"action\":\"view\",\"page\":\"/\","
            + "\"occurredAt\":\"%s\"}")
        .formatted(id, session, Instant.now().truncatedTo(ChronoUnit.SECONDS));
  }

  private static List<List<String>> raw(String condition) {
    return WAREHOUSE.rows(DBT, "select count(*) from raw.event where " + condition);
  }

  /** Tells which rows of the table are of the session; the column depends on the layer. */
  private boolean isInLake(Layer layer, String session) {
    TableSnapshot table = lake.tables().find(new TableName(layer, "web-clicks")).orElseThrow();
    return !new DuckDbEngine(lake.lake(), work, "256MB")
        .run(
            EngineJob.question(
                List.of(
                    new EngineJob.Table(
                        "t", table.columns(), table.files().stream().map(DataFile::path).toList())),
                List.of(
                    new EngineJob.Query(
                        "found", "select 1 from t where t::varchar like '%" + session + "%'"))))
        .lists()
        .getOrDefault("found", List.of())
        .isEmpty();
  }

  private void forget(Collection<String> topics) throws Exception {
    try (Admin admin =
        Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.address()))) {
      Map<TopicPartition, RecordsToDelete> all = new HashMap<>();
      for (TopicDescription topic :
          admin.describeTopics(topics).allTopicNames().get(30, TimeUnit.SECONDS).values()) {
        topic
            .partitions()
            .forEach(part ->
                all.put(
                    new TopicPartition(topic.name(), part.partition()),
                    RecordsToDelete.beforeOffset(-1)));
      }
      admin.deleteRecords(all).all().get(30, TimeUnit.SECONDS);
    }
  }

  @Test
  @DisplayName("AC-005: a person is erased from every store, and the request says so")
  void erasesPerson() throws Exception {
    String source = sender("CLICKSTREAM", "web-clicks");
    String gone = unique("session");
    String kept = unique("session");
    batch(source, CLIENT_KEY, "[" + click(unique("c"), gone) + "," + click(unique("c"), kept) + "]")
        .andExpect(status().isAccepted());
    await()
        .atMost(Duration.ofSeconds(60))
        .ignoreExceptions()
        .untilAsserted(() -> {
          assertThat(raw("data ->> 'sessionId' in ('" + gone + "', '" + kept + "')"))
              .isEqualTo(List.of(List.of("2")));
          assertThat(isInLake(Layer.BRONZE, kept)).isTrue();
        });
    ran("transform-web-clicks", "TRANSFORM", "{\"dataset\":\"web-clicks\"}");
    assertThat(isInLake(Layer.SILVER, gone)).isTrue();

    String body = "{\"personKind\":\"visitor\",\"identifier\":\"" + gone + "\"}";
    postJson(operator(), "/v1/erasures", body).andExpect(status().isForbidden());
    JsonNode request =
        body(postJson(admin(), "/v1/erasures", body).andExpect(status().isCreated()).andReturn());
    String path = "/v1/erasures/" + request.get("id").asString();
    postJson(admin(), "/v1/erasures", body).andExpect(status().isConflict());

    await()
        .atMost(Duration.ofSeconds(60))
        .untilAsserted(() -> {
          JsonNode found = body(getPath(operator(), path).andReturn());
          assertThat(found.at("/stores")).hasSize(5);
          assertThat(found.toString())
              .contains("{\"name\":\"lake-tables\",\"erasedRecords\":2,\"isClean\":true");
        });
    assertThat(isInLake(Layer.BRONZE, gone)).isFalse();
    assertThat(isInLake(Layer.SILVER, gone)).isFalse();
    assertThat(isInLake(Layer.SILVER, kept)).isTrue();
    assertThat(raw("data ->> 'sessionId' = '" + gone + "'")).isEqualTo(List.of(List.of("0")));
    assertThat(raw("data ->> 'sessionId' = '" + kept + "'")).isEqualTo(List.of(List.of("1")));
    // Kafka still has the events, and the marts are from before.
    getPath(operator(), path).andExpect(jsonPath("$.completedAt").doesNotExist());

    forget(CLICKS);
    ran("build-marts", "MARTS", "{}");
    await()
        .atMost(Duration.ofSeconds(60))
        .untilAsserted(() ->
            getPath(operator(), path)
                .andExpect(jsonPath("$.completedAt").exists())
                .andExpect(content().string(not(containsString(gone)))));
    assertThat(
            database.count("select count(*) from erasure_request where person_identifier is null"))
        .isPositive();
    assertThat(body(getPath(admin(), "/v1/audit-events?limit=100").andReturn()).toString())
        .contains("ERASURE_REQUESTED", "ERASURE_COMPLETED")
        .doesNotContain(gone);
    getPath(operator(), "/v1/erasures?limit=1")
        .andExpect(jsonPath("$.items[0].personKind").value("visitor"));
  }

  @Test
  @DisplayName("AC-004: events older than their retention are gone from Kafka and the warehouse")
  void expiresEvents() throws Exception {
    String source = unique("sender");
    String topic = "etl.clean-web-clicks.v1";
    Instant old = Instant.now().minus(Duration.ofDays(31));
    for (Instant at : List.of(old, Instant.now())) {
      WAREHOUSE.execute(
          "insert into raw.event values ('web-clicks', '"
              + source
              + "', '"
              + at
              + "', '"
              + at
              + "', '{}')");
    }
    // Events with later times come after older ones.
    forget(List.of(topic));
    kafka.send(topic, "o", "{}", old, Map.of("source", source));
    kafka.send(topic, "o", "{}", Instant.now(), Map.of("source", source));

    await()
        .atMost(Duration.ofSeconds(60))
        .untilAsserted(() -> {
          assertThat(raw("source_name = '" + source + "'")).isEqualTo(List.of(List.of("1")));
          assertThat(kafka.records(topic, source)).hasSize(1);
        });
  }

  @Test
  @DisplayName("AC-001: marts that read a dataset with a broken rule are not built")
  void holdsMartsBack() throws Exception {
    ran("build-marts", "MARTS", "{}");
    DatasetName orders = new DatasetName("orders");
    quality.record(
        List.of(new RuleResult(orders, "rows", Severity.BLOCKING, false, 0, 1, Instant.now())));
    try {
      assertThat(ran("build-marts", "MARTS", "{}").get("state").asString()).isEqualTo("COMPLETED");

      assertThat(
              database.count(
                  "select count(*) from mart where mart_name = 'order_deliveries'"
                      + " and failed_tests like '%data of orders%'"))
          .isEqualTo(1);
      assertThat(
              database.count(
                  "select count(*) from mart where mart_name = 'customer_changes'"
                      + " and failed_tests = ''"))
          .isEqualTo(1);
      await()
          .atMost(Duration.ofSeconds(20))
          .ignoreExceptions()
          .until(() ->
              meters
                      .get("kbi.etl.quality.rules-failed")
                      .tags("dataset.name", "orders", "rule.name", "rows")
                      .gauge()
                      .value()
                  == 1);
      getPath(reader(), "/v1/quality-results?limit=100")
          .andExpect(
              jsonPath("$.items[?(@.dataset == 'orders' && @.rule == 'rows')].isMet").value(false));
    } finally {
      quality.record(
          List.of(new RuleResult(orders, "rows", Severity.BLOCKING, true, 1, 1, Instant.now())));
    }
  }

  @Test
  @DisplayName("AC-003: from a gold table one gets to the events and the source of its rows")
  void showsLineage() throws Exception {
    String source = sender("WEBHOOK", "orders", "orderingKey", "\"orderId\"");
    webhook(source, SIGNING_KEY, Instant.now(), unique("id"), order(unique("o"), "PAID"))
        .andExpect(status().isAccepted());
    await()
        .atMost(Duration.ofSeconds(60))
        .until(() ->
            lake.tables().find(new TableName(Layer.BRONZE, "orders")).stream()
                .flatMap(table -> table.files().stream())
                .anyMatch(file -> source.equals(file.partition().get("source"))));
    ran("transform-orders", "TRANSFORM", "{\"dataset\":\"orders\"}");

    long version =
        lake.tables().find(new TableName(Layer.GOLD, "order-totals")).orElseThrow().version();
    String path = "/v1/tables/gold/order-totals/versions/" + version + "/inputs";
    JsonNode inputs =
        body(getPath(reader(), path + "?limit=100").andExpect(status().isOk()).andReturn());
    // The tables of the shared lake may have runs of other tests as well.
    assertThat(inputs.get("items").values())
        .anySatisfy(input -> {
          assertThat(input.get("kind").asString()).isEqualTo("TOPIC");
          assertThat(input.get("untilOffset").asLong()).isPositive();
        });
    getPath(reader(), "/v1/tables/gold/order-totals/versions/99999/inputs")
        .andExpect(status().isNotFound());
    getPath(reader(), path + "?limit=0").andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("FR-003: events that a consumer does not take are counted for each topic")
  void countsWaitingEvents() throws Exception {
    String source = sender("WEBHOOK", "orders", "orderingKey", "\"orderId\"");
    webhook(source, SIGNING_KEY, Instant.now(), unique("id"), order(unique("o"), "PAID"))
        .andExpect(status().isAccepted());
    kafka.send("etl.raw-shipments.v1.dlt", "s", "{}", Instant.now(), Map.of("source", source));
    KafkaBacklog backlog =
        new KafkaBacklog(
            new AdminClientAccess(
                Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.address())));
    Set<String> topics = Set.of("etl.raw-orders.v1", "etl.raw-shipments.v1.dlt", "etl.unknown");

    assertThat(backlog.since(topics, Instant.now().minus(Duration.ofMinutes(1))))
        .containsKey("etl.raw-orders.v1")
        .hasEntrySatisfying("etl.raw-shipments.v1.dlt", letters -> assertThat(letters).isPositive())
        .doesNotContainKey("etl.unknown");
    assertThat(backlog.waiting("nobody", topics, Instant.now())).isEmpty();
    // The marks at the end of transactions are no events that wait.
    await()
        .atMost(Duration.ofSeconds(60))
        .untilAsserted(() -> {
          for (String group : List.of("etl-stream", "etl-lakehouse")) {
            assertThat(backlog.waiting(group, Set.of("etl.raw-orders.v1"), Instant.now()))
                .as(group)
                .containsEntry("etl.raw-orders.v1", 0L);
          }
          assertThat(backlog.waiting("etl-warehouse", Set.of("etl.clean-orders.v1"), Instant.now()))
              .containsEntry("etl.clean-orders.v1", 0L);
        });
  }
}
