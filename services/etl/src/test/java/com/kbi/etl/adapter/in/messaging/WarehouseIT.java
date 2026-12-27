package com.kbi.etl.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.adapter.out.contract.YamlPublishedCatalog;
import com.kbi.etl.adapter.out.persistence.PostgresPublishedRows;
import com.kbi.etl.application.model.query.RowQuery;
import com.kbi.etl.application.model.result.PublishedColumn;
import com.kbi.etl.application.model.result.PublishedDataset;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.domain.model.Layer;
import com.kbi.etl.domain.model.TableName;
import com.kbi.etl.support.Lake;
import com.kbi.etl.support.MartWarehouse;
import com.kbi.etl.support.StreamTest;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

@TestPropertySource(
    properties = {
      "etl.features.lakehouse=true",
      "etl.features.orchestrator=true",
      "etl.features.warehouse=true",
      "etl.lakehouse.archive-interval=500ms",
      "etl.orchestrator.retry-delay=10ms",
      "etl.warehouse.check-interval=500ms",
      "etl.warehouse.query-limit=2s",
      // An empty database takes more than 80% of it.
      "etl.warehouse.disk-limit=8MB"
    })
@DisplayName("PRD-022: the warehouse and its marts")
class WarehouseIT extends StreamTest {

  private static final Lake LAKE = Lake.shared();
  private static final MartWarehouse WAREHOUSE = MartWarehouse.shared();
  private static final String READER = "etl_reader";
  private static final String SINK = "etl_sink";
  private static final String DBT = "etl_dbt";

  @TempDir(cleanup = CleanupMode.NEVER)
  static Path work;

  @Autowired private MeterRegistry meters;
  @Autowired private LakehousePorts lake;

  @DynamicPropertySource
  static void warehouse(DynamicPropertyRegistry registry) {
    LAKE.register(registry);
    WAREHOUSE.register(registry);
    registry.add("etl.lakehouse.work-directory", work::toString);
  }

  private String orders(String... orders) throws Exception {
    String source = sender("WEBHOOK", "orders", "orderingKey", "\"orderId\"");
    for (String order : orders) {
      webhook(source, SIGNING_KEY, Instant.now(), unique("id"), order)
          .andExpect(status().isAccepted());
    }
    return source;
  }

  private static void loaded(String source, int events) {
    await()
        .atMost(Duration.ofSeconds(60))
        .untilAsserted(
            () -> assertThat(raw(source)).isEqualTo(List.of(List.of(Integer.toString(events)))));
  }

  private static List<List<String>> raw(String source) {
    return WAREHOUSE.rows(
        DBT, "select count(*) from raw.event where source_name = '" + source + "'");
  }

  private JsonNode built() throws Exception {
    return ran("build-marts", "MARTS", "{}");
  }

  private double gauge(String name, String mart) {
    return meters.get(name).tag("mart.name", mart).gauge().value();
  }

  @Test
  @DisplayName("AC-001: an event that comes twice is soon in raw and gives one staging row")
  void loadsEventOnce() throws Exception {
    String source = orders(order("o-1", "PAID"));
    String event = clean("orders", source, 1).getFirst().toString();
    loaded(source, 1);

    // As the processor writes it again after a crash, and as a sender repeats it after a day.
    ObjectNode later = (ObjectNode) json.readTree(event);
    later.put("time", Instant.now().plus(Duration.ofHours(25)).toString());
    for (String repeated : List.of(event, later.toString())) {
      kafka.send("etl.clean-orders.v1", "o-1", repeated, Instant.now(), Map.of("source", source));
    }
    loaded(source, 2);

    assertThat(built().get("state").asString()).isEqualTo("COMPLETED");
    assertThat(
            WAREHOUSE.rows(
                DBT,
                "select order_id, order_status from staging.stg_orders where source_name = '"
                    + source
                    + "'"))
        .isEqualTo(List.of(List.of("o-1", "PAID")));
  }

  @Test
  @DisplayName("FR-001: a null character, which PostgreSQL cannot hold, is replaced")
  void replacesNullCharacter() throws Exception {
    String source = unique("sender");
    for (String data : List.of("{\"orderId\":\"a\\u0000b\"}", "{\"orderId\":\"d\\\\u0000\"}")) {
      kafka.send(
          "etl.clean-orders.v1",
          "o",
          "{\"id\":\""
              + unique("id")
              + "\",\"source\":\"/etl/sources/"
              + source
              + "\",\"time\":\"2026-12-26T09:30:00Z\",\"data\":"
              + data
              + "}",
          Instant.now(),
          Map.of("source", source));
    }

    loaded(source, 2);
    assertThat(
            WAREHOUSE.rows(
                DBT,
                "select data ->> 'orderId' from raw.event where source_name = '"
                    + source
                    + "' order by 1"))
        .isEqualTo(List.of(List.of("a" + Character.toString(0xFFFD) + "b"), List.of("d\\u0000")));
  }

  @Test
  @DisplayName("AC-002: the run loads gold tables and builds all marts, also of old days")
  void buildsMarts() throws Exception {
    String order = unique("o");
    String source =
        orders(
            order(order, "PAID"), order(unique("o"), "PAID").replace("2026-12-26", "2019-04-01"));
    loaded(source, 2);
    await()
        .atMost(Duration.ofSeconds(60))
        .until(() ->
            lake.tables().find(new TableName(Layer.BRONZE, "orders")).stream()
                .flatMap(table -> table.files().stream())
                .anyMatch(file -> source.equals(file.partition().get("source"))));
    ran("transform-orders", "TRANSFORM", "{\"dataset\":\"orders\"}");

    assertThat(built().get("state").asString()).isEqualTo("COMPLETED");

    assertThat(
            WAREHOUSE.rows(
                READER,
                "select order_status, currency_code, order_count from marts.orders_by_day"
                    + " where changed_on = '2019-04-01'"))
        .isEqualTo(List.of(List.of("PAID", "EUR", "1")));
    assertThat(
            WAREHOUSE.rows(
                READER,
                "select order_status, shipment_count from marts.order_deliveries where order_id = '"
                    + order
                    + "'"))
        .isEqualTo(List.of(List.of("PAID", "0")));
    assertThat(
            WAREHOUSE.rows(
                READER,
                "select table_name from information_schema.tables where table_schema = 'marts'"
                    + " order by 1"))
        .isEqualTo(
            List.of(
                List.of("business_metrics"),
                List.of("customer_changes"),
                List.of("order_deliveries"),
                List.of("orders_by_day")));
    assertThat(
            database.count(
                "select count(*) from mart where failed_tests = '' and refreshed_at is not null"
                    + " and owner_name = '@khoatx95'"))
        .isEqualTo(4);
  }

  @Test
  @DisplayName(
      "AC-003: a mart whose test fails keeps its last version, and a gauge tells the alert")
  void keepsLastVersion() throws Exception {
    built();
    List<List<String>> before =
        WAREHOUSE.rows(READER, "select * from marts.orders_by_day order by 1");
    String rows =
        " raw.gold_order_totals values ('2018-01-01', 'PAID', 'EUR', 1, 1), "
            + "('2018-01-01', 'PAID', 'EUR', 2, 2)";
    WAREHOUSE.execute("insert into" + rows);
    try {
      JsonNode run = built();

      assertThat(run.get("state").asString()).isEqualTo("FAILED");
      assertThat(run.toString()).contains("orders_by_day (unique_together_orders_by_day");
      assertThat(WAREHOUSE.rows(READER, "select * from marts.orders_by_day order by 1"))
          .isEqualTo(before);
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() -> gauge("kbi.etl.warehouse.mart-refused", "orders_by_day") == 1);
      assertThat(gauge("kbi.etl.warehouse.mart-refused", "order_deliveries")).isZero();
      assertThat(gauge("kbi.etl.warehouse.mart-overdue", "orders_by_day")).isZero();
    } finally {
      WAREHOUSE.execute("delete from raw.gold_order_totals where changed_on = '2018-01-01'");
    }
    assertThat(built().get("state").asString()).isEqualTo("COMPLETED");
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> gauge("kbi.etl.warehouse.mart-refused", "orders_by_day") == 0);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "etl_reader | select * from raw.event",
        "etl_reader | select * from staging.stg_orders",
        "etl_reader | create table marts.mine (a int)",
        "etl_reader | create temporary table mine (a int)",
        "etl_sink | select * from marts.orders_by_day",
        "etl_sink | create table staging.mine (a int)",
        "etl_sink | update raw.event set event_id = 'x'",
        "etl_dbt | delete from raw.event",
        "etl_dbt | create table raw.mine (a int)"
      })
  @DisplayName("AC-005: each role can do only what its component needs")
  void separatesRoles(String role, String sql) throws Exception {
    built();

    assertThatThrownBy(() -> WAREHOUSE.execute(role, sql))
        .isInstanceOfSatisfying(
            MartWarehouse.UncheckedSqlException.class,
            // A reader's transactions are read-only before its rights matter.
            e -> assertThat(e.state()).isIn("42501", "25006"));
  }

  /**
   * Kafka and dbt decide the types of the marts, so only built ones tell whether they are right.
   */
  @Test
  @DisplayName("PRD-024 FR-003: the data API can filter and page each published mart")
  void servesMarts() throws Exception {
    built();
    PostgresPublishedRows rows = new PostgresPublishedRows(WAREHOUSE.source("etl_api"));

    for (PublishedDataset dataset :
        new YamlPublishedCatalog(new ClassPathResource("datasets.yaml"), json).datasets()) {
      if (!dataset.isGold()) {
        Map<PublishedColumn, Object> filters =
            dataset.columns().stream()
                .filter(PublishedColumn::isFilter)
                .collect(Collectors.toMap(column -> column, WarehouseIT::value));
        List<Object> after = dataset.key().stream().map(WarehouseIT::value).toList();

        assertThat(rows.read(new RowQuery(dataset, filters, after, 2)))
            .as(dataset.name().value())
            .isEmpty();
        rows.read(new RowQuery(dataset, Map.of(), List.of(), 2));
      }
    }
  }

  private static Object value(PublishedColumn column) {
    return switch (column.type().name()) {
      case "BIGINT" -> 7L;
      case "BOOLEAN" -> true;
      case "DATE" -> LocalDate.EPOCH;
      case "TIMESTAMP" -> Instant.EPOCH;
      default -> "none";
    };
  }

  @Test
  @DisplayName("AC-006: a query over the limit is stopped, also when the reader raises the limit")
  void stopsLongQueries() {
    assertThat(WAREHOUSE.rows(READER, "show statement_timeout"))
        .isEqualTo(List.of(List.of("1min")));

    assertThatThrownBy(
            () -> WAREHOUSE.execute(READER, "set statement_timeout = 0; select pg_sleep(61)"))
        .isInstanceOfSatisfying(
            MartWarehouse.UncheckedSqlException.class,
            e -> assertThat(e.state()).isEqualTo("57014"));
    assertThat(meters.get("kbi.etl.warehouse.queries-stopped").counter().count()).isPositive();
    // The sink is no reader.
    assertThat(WAREHOUSE.rows(SINK, "select pg_sleep(4), 1")).hasSize(1);
  }

  @Test
  @DisplayName("AC-006: connection 21 of the reader is refused")
  void limitsConnections() throws SQLException {
    List<Connection> open = new ArrayList<>();
    try {
      for (int i = 0; i < 20; i++) {
        open.add(WAREHOUSE.as(READER));
      }
      assertThatThrownBy(() -> open.add(WAREHOUSE.as(READER)))
          .isInstanceOfSatisfying(
              SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("53300"));
    } finally {
      for (Connection connection : open) {
        connection.close();
      }
    }
  }

  @Test
  @DisplayName("AC-006: the gauge shows more than 80% of a small disk limit")
  void measuresSize() {
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> meters.get("kbi.etl.warehouse.disk-used-ratio").gauge().value() > 0.8);
  }

  @Test
  @DisplayName("FR-003: the server of dbt builds only for whoever knows its password")
  void asksForPassword() throws InterruptedException {
    assertThat(WAREHOUSE.status("POST", "/builds", null)).isEqualTo(401);
    assertThat(WAREHOUSE.status("POST", "/builds", "wrong")).isEqualTo(401);
    assertThat(WAREHOUSE.status("GET", "/builds", null)).isEqualTo(404);
  }
}
