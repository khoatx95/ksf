package com.kbi.etl.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.adapter.out.persistence.PostgresWorkspaces;
import com.kbi.etl.application.port.out.Workspaces;
import com.kbi.etl.support.Lake;
import com.kbi.etl.support.MartWarehouse;
import com.kbi.etl.support.StreamTest;
import com.kbi.etl.support.TokenIssuer;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.listener.ConcurrentMessageListenerContainer;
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
      "etl.features.dashboards-and-sharing=true",
      "etl.orchestrator.retry-delay=10ms",
      "etl.warehouse.check-interval=300ms",
      "etl.warehouse.query-limit=2s",
      "etl.sharing.analysts=ana,ben-two"
    })
@DisplayName("PRD-026: live boards, metrics and the workspaces of analysts")
class SharingIT extends StreamTest {

  private static final Lake LAKE = Lake.shared();
  private static final MartWarehouse WAREHOUSE = MartWarehouse.shared();
  private static final String DASHBOARDS = "etl_dashboards";
  private static final String ANA = "ana";
  private static final String BEN = "ben-two";
  private static final String DENIED = "42501";

  @TempDir(cleanup = CleanupMode.NEVER)
  static Path work;

  @Autowired private Workspaces workspaces;
  @Autowired private MeterRegistry meters;
  @Autowired private ConcurrentMessageListenerContainer<String, String> liveTopics;

  private long lastEvents;

  @DynamicPropertySource
  static void warehouse(DynamicPropertyRegistry registry) {
    LAKE.register(registry);
    WAREHOUSE.register(registry);
    registry.add("etl.lakehouse.work-directory", work::toString);
  }

  /** Empty workspaces, and passwords as the directory has them in the deployment. */
  @BeforeEach
  void admit() throws Exception {
    PostgresWorkspaces.open(WAREHOUSE.source("etl_warehouse"), List.of(ANA, BEN));
    WAREHOUSE.admit(ANA);
    WAREHOUSE.admit(BEN);
    workspaces.expire(Instant.now().plus(Duration.ofDays(1)), true);
    open(ANA);
  }

  private static void open(String analyst) {
    await().atMost(Duration.ofSeconds(20)).until(() -> isOpen(analyst));
  }

  private static boolean isOpen(String analyst) {
    return "t"
        .equals(
            WAREHOUSE
                .rows(
                    "etl_sink",
                    "select has_schema_privilege('"
                        + analyst
                        + "', 'workspace_"
                        + analyst
                        + "', 'create')")
                .getFirst()
                .getFirst());
  }

  private void built(Map<String, Integer> paidByDay) throws Exception {
    // Makes the gold table, which has its own tests in WarehouseIT.
    ran("build-marts", "MARTS", "{}");
    WAREHOUSE.execute("delete from raw.gold_order_totals where currency = 'XTS'");
    for (Map.Entry<String, Integer> day : paidByDay.entrySet()) {
      WAREHOUSE.execute(
          "insert into raw.gold_order_totals values ('%1$s', 'PAID', 'XTS', 2, %2$d),"
                  .formatted(day.getKey(), day.getValue())
              + " ('%1$s', 'SHIPPED', 'XTS', 1, 500), ('%1$s', 'CANCELLED', 'XTS', 9, 9999)"
                  .formatted(day.getKey()));
    }
    assertThat(ran("build-marts", "MARTS", "{}").get("state").asString()).isEqualTo("COMPLETED");
  }

  private static void refused(String role, String sql, String... states) {
    assertThatThrownBy(() -> WAREHOUSE.execute(role, sql))
        .as("%s", sql)
        .isInstanceOfSatisfying(
            MartWarehouse.UncheckedSqlException.class,
            e -> assertThat(List.of(states)).contains(e.state()));
  }

  @Test
  @DisplayName("AC-002: an event is on the live board within 10 seconds, with its age")
  void showsEvent() throws Exception {
    String source = sender("WEBHOOK", "orders", "orderingKey", "\"orderId\"");
    // The first event waits until the stream and its topics are up.
    send(source, Instant.now());
    await().atMost(Duration.ofSeconds(60)).until(() -> events() > 0);

    long before = events();
    Instant sent = Instant.now();
    send(source, sent);

    await()
        .atMost(Duration.ofSeconds(10))
        .pollInterval(Duration.ofMillis(200))
        .untilAsserted(() -> {
          JsonNode board = board();
          assertThat(events()).isGreaterThan(before);
          assertThat(Instant.parse(board.get("latestEventAt").asString()))
              .isAfterOrEqualTo(sent.minusSeconds(1));
          assertThat(board.get("ageSeconds").asLong()).isBetween(0L, 10L);
        });
    getPath(reader(), "/v1/live-boards/no-such-one").andExpect(status().isNotFound());
    getPath(issuer.token("nobody", "stranger"), "/v1/live-boards/orders")
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("AC-002: a reader that was interrupted counts no event twice")
  void goesOnCounting() throws Exception {
    String source = sender("WEBHOOK", "orders", "orderingKey", "\"orderId\"");
    send(source, Instant.now());
    await().atMost(Duration.ofSeconds(60)).until(() -> events() > 0);
    // Another test may still have events on their way.
    await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(30)).until(this::isQuiet);
    final long before = events();

    liveTopics.stop();
    send(source, Instant.now());
    liveTopics.start();

    await().atMost(Duration.ofSeconds(30)).until(() -> events() > before);
    await()
        .during(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(5))
        .until(() -> events() == before + 1);
  }

  private boolean isQuiet() throws Exception {
    long now = events();
    boolean isQuiet = now == lastEvents;
    lastEvents = now;
    return isQuiet;
  }

  private void send(String source, Instant at) throws Exception {
    webhook(source, SIGNING_KEY, at, unique("id"), order(unique("o"), "PAID"))
        .andExpect(status().isAccepted());
  }

  private JsonNode board() throws Exception {
    return body(getPath(reader(), "/v1/live-boards/orders").andExpect(status().isOk()).andReturn());
  }

  private long events() throws Exception {
    return board().get("minutes").valueStream().mapToLong(m -> m.get("events").asLong()).sum();
  }

  @Test
  @DisplayName("FR-003: a browser gets the page without a token, and with it no data")
  void servesPage() throws Exception {
    mvc.perform(get("/boards")).andExpect(status().isFound());
    mvc.perform(get("/boards/"))
        .andExpect(status().isOk())
        .andExpect(forwardedUrl("/boards/index.html"));
    for (String file : List.of("index.html", "board.js", "board.css")) {
      mvc.perform(get("/boards/" + file))
          .andExpect(status().isOk())
          .andExpect(
              header()
                  .string(
                      "Content-Security-Policy",
                      containsString("connect-src 'self' https://sso.test;")));
    }
    mvc.perform(get("/boards/settings"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.issuer").value(TokenIssuer.ISSUER))
        .andExpect(jsonPath("$.clientId").value("etl-boards"))
        .andExpect(jsonPath("$.datasets").value(hasItem("orders")));
    mvc.perform(get("/boards/none.html")).andExpect(status().isNotFound());
    mvc.perform(get("/v1/live-boards/orders")).andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("AC-001: dashboards and the notebook read the same metric, and never raw data")
  void definesMetricsOnce() throws Exception {
    built(Map.of("2020-01-01", 1500, "2020-01-02", 700));
    JsonNode notebook =
        json.readTree(Files.readString(Path.of("notebooks", "business-metrics.ipynb")));
    String cell =
        notebook
            .get("cells")
            .valueStream()
            .map(part ->
                String.join("", part.get("source").valueStream().map(JsonNode::asString).toList()))
            .filter(text -> text.startsWith("METRICS"))
            .findFirst()
            .orElseThrow();
    String sql = cell.split("\"\"\"", -1)[1];

    List<List<String>> figures = WAREHOUSE.rows(ANA, sql);

    assertThat(figures)
        .contains(List.of("2020-01-01", "XTS", "20.00"), List.of("2020-01-02", "XTS", "12.00"))
        .isEqualTo(WAREHOUSE.rows(DASHBOARDS, sql));
    assertThat(
            WAREHOUSE.rows(
                DASHBOARDS,
                "select metric_name, metric_value from marts.business_metrics"
                    + " where measured_on = '2020-01-01' and currency_code = 'XTS' order by 1"))
        .isEqualTo(
            List.of(
                List.of("average_order_value", "6.67"),
                List.of("gross_revenue", "20.00"),
                List.of("order_count", "3")));
    for (String reader : List.of(DASHBOARDS, ANA)) {
      WAREHOUSE.execute(reader, "select customer_id, city_name from marts.customer_changes");
      refused(reader, "select customer_name from marts.customer_changes", DENIED);
      refused(reader, "select * from raw.event", DENIED);
      refused(reader, "select * from staging.stg_orders", DENIED);
    }
    refused(DASHBOARDS, "create table marts.mine (a int)", "25006", DENIED);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "create table marts.mine (a int)",
        "create table raw.mine (a int)",
        "create table public.mine (a int)",
        "create table \"workspace_ben-two\".mine (a int)",
        "create temporary table mine (a int)",
        "create schema mine",
        "create view mine as select 1",
        "create materialized view mine as select 1 as a",
        "create function mine() returns int language sql as 'select 1'",
        "delete from marts.orders_by_day",
        "select lo_create(0)",
        "set role etl_sink",
        "set temp_file_limit = -1",
        "select raw.measure_workspaces()"
      })
  @DisplayName("FR-004: an analyst writes tables of the own workspace and nothing else")
  void writesNowhereElse(String sql) throws Exception {
    if (WAREHOUSE
        .rows("etl_warehouse", "select 1 from pg_tables where schemaname = 'marts'")
        .isEmpty()) {
      built(Map.of());
    }
    WAREHOUSE.execute(ANA, "create table days as select * from marts.orders_by_day");
    WAREHOUSE.execute(ANA, "drop table days");

    refused(ANA, sql, DENIED);
  }

  @Test
  @DisplayName("AC-003: a query over the limit is stopped, and marts go on being refreshed")
  void limitsAnalysts() throws Exception {
    built(Map.of());
    assertThat(WAREHOUSE.rows(ANA, "show statement_timeout")).isEqualTo(List.of(List.of("1min")));
    refused(ANA, "set statement_timeout = 0; select pg_sleep(61)", "57014");
    // A type of a mart in a table must not hold the mart.
    WAREHOUSE.execute(ANA, "create table kept (day marts.orders_by_day, note text)");

    try (Connection open = WAREHOUSE.as(ANA);
        Statement statement = open.createStatement()) {
      open.setAutoCommit(false);
      statement.execute("select count(*) from marts.orders_by_day");

      built(Map.of("2020-01-01", 1500));

      assertThatThrownBy(() -> statement.execute("select 1")).isInstanceOf(SQLException.class);
    }
    assertThat(
            WAREHOUSE.rows(
                ANA, "select count(*) from marts.orders_by_day where currency_code = 'XTS'"))
        .isEqualTo(List.of(List.of("3")));
    WAREHOUSE.execute(ANA, "select note from kept");
  }

  @Test
  @DisplayName("FR-004: who takes too much space can write again once there is less")
  void limitsSpace() {
    String rows = " select repeat(md5(n::text), 30) from generate_series(1, 4000) n";
    WAREHOUSE.execute(ANA, "create table many as" + rows);

    await().atMost(Duration.ofSeconds(20)).until(() -> !isOpen(ANA));
    refused(ANA, "insert into many" + rows, DENIED);
    refused(ANA, "create table more (a int)", DENIED);
    assertThat(isOpen(BEN)).isTrue();
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() ->
            meters.get("kbi.etl.workspaces.used-ratio").tag("workspace.name", ANA).gauge().value()
                > 1);
    WAREHOUSE.execute(ANA, "truncate many");

    open(ANA);
    await()
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> WAREHOUSE.execute(ANA, "insert into many values ('a')"));
  }

  @Test
  @DisplayName("Tables are deleted after their time, and rows about a person on request")
  void deletesCopies() {
    WAREHOUSE.execute(
        ANA,
        "create table people as select * from (values (7, 'a b'), (77, 'a'), (8, '7')) p (id,"
            + " name); revoke all on people from ana; alter table people enable row level security;"
            + " alter table people force row level security");
    workspaces.measure();

    assertThat(workspaces.erase("7", false)).isEqualTo(2);
    assertThat(workspaces.erase("7", true)).isEqualTo(2);
    assertThat(workspaces.erase("7", true)).isZero();
    assertThat(workspaces.erase("a.b", true)).isZero();
    assertThat(workspaces.erase("a b", false)).isZero();
    assertThat(workspaces.erase("77", false)).isEqualTo(1);

    assertThat(workspaces.expire(Instant.now().minus(Duration.ofDays(30)), true)).isZero();
    assertThat(workspaces.expire(Instant.now().plusSeconds(60), false)).isEqualTo(1);
    assertThat(workspaces.expire(Instant.now().plusSeconds(60), true)).isEqualTo(1);
    refused(ANA, "select * from people", "42P01");
  }

  @Test
  @DisplayName("FR-004: who is no analyst any more cannot sign in")
  void locksOut() {
    PostgresWorkspaces.open(WAREHOUSE.source("etl_warehouse"), List.of(BEN));

    assertThatThrownBy(() -> WAREHOUSE.as(ANA))
        .isInstanceOfSatisfying(
            SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("28000"));
    assertThatThrownBy(
            () -> PostgresWorkspaces.open(WAREHOUSE.source("etl_warehouse"), List.of("etl_sink")))
        .hasMessageContaining("not one of an analyst");
  }
}
