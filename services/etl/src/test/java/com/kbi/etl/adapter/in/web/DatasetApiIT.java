package com.kbi.etl.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.support.ApiTest;
import com.kbi.etl.support.Contract;
import com.kbi.etl.support.PublishedWarehouse;
import com.kbi.etl.support.TokenIssuer;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.search.Search;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

@TestPropertySource(properties = {"etl.features.data-api=true", "etl.data-api.query-limit=1s"})
@DisplayName("PRD-024: published data for applications and partners")
class DatasetApiIT extends ApiTest {

  private static final PublishedWarehouse WAREHOUSE = PublishedWarehouse.shared();
  private static final String DAYS = "/v1/datasets/orders-by-day/records";
  private static final String DELIVERIES = "/v1/datasets/order-deliveries/records";
  private static final String CUSTOMERS = "/v1/datasets/customer-changes/records";

  @Autowired private MeterRegistry meters;

  @DynamicPropertySource
  static void warehouse(DynamicPropertyRegistry registry) {
    WAREHOUSE.register(registry);
  }

  @BeforeEach
  void publish() {
    PublishedWarehouse.publish(database);
  }

  /** A token of a client with the scopes and no role, as partners have it. */
  private String client(String name, String... scopes) {
    return issuer.sign(
        TokenIssuer.claims("service-account-" + name)
            .claim("resource_access", null)
            .claim("azp", name)
            .claim("scope", String.join(" ", scopes))
            .build());
  }

  private String partner() {
    return client(unique("partner"), "profile", "dataset:orders-by-day");
  }

  private String application() {
    return client(
        unique("application"),
        "dataset:orders-by-day",
        "dataset:order-deliveries",
        "dataset:customer-changes",
        "dataset:order-totals");
  }

  private JsonNode page(String token, String path) throws Exception {
    MvcResult result = getPath(token, path).andExpect(status().isOk()).andReturn();
    assertThat(Contract.violations(result)).isEmpty();
    return body(result);
  }

  private JsonNode graph(String token, String query) throws Exception {
    MvcResult result =
        postJson(token, "/v1/graphql", json.writeValueAsString(Map.of("query", query)))
            .andExpect(status().isOk())
            .andReturn();
    assertThat(Contract.violations(result)).isEmpty();
    return body(result);
  }

  private static List<String> texts(JsonNode items, String field) {
    return items.valueStream().map(item -> item.required(field).asString()).toList();
  }

  @Test
  @DisplayName("AC-001: to a partner another dataset looks like one that does not exist")
  void hidesOtherDatasets() throws Exception {
    String partner = partner();

    assertThat(texts(page(partner, "/v1/datasets").get("items"), "name"))
        .containsExactly("orders-by-day");
    page(partner, DAYS);
    String hidden = refusal(partner, DELIVERIES);
    assertThat(hidden)
        .contains("NOT_FOUND")
        .isEqualTo(refusal(partner, "/v1/datasets/no-such-one/records"))
        .isEqualTo(refusal(partner, "/v1/datasets/secret-plans/records"));
    // The same with what only an existing dataset would refuse.
    assertThat(refusal(partner, DELIVERIES + "?nothing=1&cursor=eA")).isEqualTo(hidden);

    JsonNode unknown = graph(partner, "{orderDeliveries{items{orderId}}}");
    assertThat(unknown.toString())
        .contains("FieldUndefined")
        .isEqualTo(
            graph(partner, "{orderDeliveriez{items{orderId}}}")
                .toString()
                .replace("Deliveriez", "Deliveries"));
    assertThat(graph(partner, "{__schema{types{name}}}").toString())
        .contains("OrdersByDay")
        .doesNotContain("OrderDeliveries", "CustomerChanges");
  }

  private String refusal(String token, String path) throws Exception {
    MvcResult result = getPath(token, path).andExpect(status().isNotFound()).andReturn();
    if (path.startsWith(DELIVERIES)) {
      assertThat(Contract.responseViolations(result)).isEmpty();
    }
    return ((ObjectNode) body(result)).without("traceId").without("instance").toString();
  }

  @Test
  @DisplayName("FR-001: nothing without a valid token, and nothing else with one of a partner")
  void needsToken() throws Exception {
    mvc.perform(get(DAYS)).andExpect(status().isUnauthorized());
    mvc.perform(post("/v1/graphql").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isUnauthorized());
    String elsewhere =
        issuer.sign(
            TokenIssuer.claims("x")
                .audience("factory-api")
                .claim("scope", "dataset:orders-by-day")
                .build());
    getPath(elsewhere, DAYS).andExpect(status().isUnauthorized());

    for (String path : List.of("/v1/sources", "/v1/jobs", "/v1/audit-events")) {
      getPath(partner(), path).andExpect(status().isForbidden());
    }
    assertThat(page(admin(), "/v1/datasets").get("items")).isEmpty();
  }

  @Test
  @DisplayName("AC-002: 1,000 records come in 10 pages, each within 500 ms at p95")
  void readsPages() throws Exception {
    String application = application();
    List<String> orders = new ArrayList<>();
    List<Duration> times = new ArrayList<>();
    for (int round = 0; round < 3; round++) {
      orders.clear();
      String cursor = "";
      for (int i = 0; i < 10; i++) {
        long start = System.nanoTime();
        JsonNode page = page(application, DELIVERIES + "?limit=100" + cursor);
        times.add(Duration.ofNanos(System.nanoTime() - start));
        orders.addAll(texts(page.get("items"), "orderId"));
        cursor = "&cursor=" + page.get("nextCursor").asString();
      }
    }

    assertThat(orders).hasSize(1000).doesNotHaveDuplicates().isSorted().contains("o-0001000");
    times.sort(null);
    assertThat(times.get((int) Math.ceil(times.size() * 0.95) - 1))
        .isLessThan(Duration.ofMillis(500));
  }

  @Test
  @DisplayName("FR-004: the last page has no cursor, also with keys that hold separators")
  void endsPages() throws Exception {
    List<String> changes = new ArrayList<>();
    String cursor = "";
    for (int i = 0; i < 3; i++) {
      JsonNode page = page(application(), CUSTOMERS + "?limit=1" + cursor);
      changes.addAll(texts(page.get("items"), "changeId"));
      cursor = page.has("nextCursor") ? "&cursor=" + page.get("nextCursor").asString() : "end";
    }

    assertThat(changes).containsExactly("3:a:1", "3:a:2", "ü");
    assertThat(cursor).isEqualTo("end");
  }

  @Test
  @DisplayName("FR-004: records are filtered by the fields of the contract only")
  void filters() throws Exception {
    JsonNode day = page(partner(), DAYS + "?changedOn=2026-01-03&orderStatus=PAID").get("items");
    assertThat(day).hasSize(1);
    assertThat(day.get(0).get("amountCents").asLong()).isEqualTo(200);
    assertThat(page(application(), CUSTOMERS + "?isDeleted=true").get("items")).hasSize(1);
    assertThat(page(application(), DELIVERIES + "?orderStatus=OPEN&limit=2").get("items"))
        .hasSize(2);
    // A value is never a part of the statement.
    assertThat(page(partner(), DAYS + "?orderStatus=' or ''='").get("items")).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "amountCents=1, UNKNOWN_FILTER",
    "order_status=PAID, UNKNOWN_FILTER",
    "changedOn=yesterday, INVALID_FILTER",
    "orderStatus=PAID&orderStatus=OPEN, INVALID_FILTER",
    "orderStatus=%00, INVALID_FILTER",
    "%C2%B2%07v%C2%BB=null&%C2%A2%F3%92%B3%8E%F0%A5%B0%8A=, INVALID_REQUEST",
    "limit=101, INVALID_REQUEST",
    "limit=0, INVALID_REQUEST",
    "cursor=!, INVALID_REQUEST",
    "cursor=eA, INVALID_REQUEST",
    // 9:2026-01-01 and 10:2026-01-01 without the other values
    "cursor=OToyMDI2LTAxLTAx, INVALID_REQUEST",
    "cursor=MTA6MjAyNi0wMS0wMQ, INVALID_REQUEST"
  })
  @DisplayName("FR-004: another filter, limit or cursor is refused")
  void refusesParameters(String query, String code) throws Exception {
    MvcResult result =
        perform(get(URI.create(DAYS + "?" + query)), partner())
            .andExpect(status().isBadRequest())
            .andReturn();

    assertThat(body(result).get("code").asString()).isEqualTo(code);
    assertThat(Contract.responseViolations(result)).isEmpty();
  }

  @Test
  @DisplayName(
      "AC-004: a restricted field needs its scope, and an answer tells how old the data is")
  void hidesRestrictedField() throws Exception {
    JsonNode page = page(application(), CUSTOMERS);
    assertThat(page.get("refreshedAt").asString())
        .isEqualTo(PublishedWarehouse.REFRESHED.toString());
    assertThat(page.get("items").get(0).has("customerName")).isFalse();
    assertThat(page.get("items").get(0).get("cityName").asString()).isEqualTo("Bonn");
    assertThat(page.get("items").get(1).get("cityName").isNull()).isTrue();
    assertThat(page(application(), "/v1/datasets").toString()).doesNotContain("customerName");
    assertThat(graph(application(), "{customerChanges{items{customerName}}}").toString())
        .contains("FieldUndefined");

    String trusted =
        client(unique("a"), "dataset:customer-changes", "dataset:customer-changes:restricted");
    assertThat(page(trusted, CUSTOMERS).get("items").get(0).get("customerName").asString())
        .isEqualTo("Ada");
    JsonNode data =
        graph(trusted, "{customerChanges(limit:1){refreshedAt items{customerName changedAt}}}")
            .get("data")
            .get("customerChanges");
    assertThat(data.get("refreshedAt").asString())
        .isEqualTo(PublishedWarehouse.REFRESHED.toString());
    assertThat(data.get("items").get(0).get("customerName").asString()).isEqualTo("Ada");
    assertThat(data.get("items").get(0).get("changedAt").asString())
        .isEqualTo("2026-01-02T03:04:05Z");
    // The scope for the restricted fields alone is none for the dataset.
    getPath(client("b", "dataset:customer-changes:restricted"), CUSTOMERS)
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("FR-003: gold tables are served as well, and a mart that was never published is not")
  void servesGold() throws Exception {
    JsonNode page = page(application(), "/v1/datasets/order-totals/records?changedOn=2026-01-01");
    assertThat(page.get("items").get(0).get("orders").asLong()).isEqualTo(2);
    assertThat(Instant.parse(page.get("refreshedAt").asString()))
        .isBefore(Instant.now().plusSeconds(60));

    database.execute("update mart set refreshed_at = null where mart_name = 'orders_by_day'");
    getPath(application(), DAYS).andExpect(status().isNotFound());
    assertThat(page(partner(), "/v1/datasets").get("items").get(0).has("refreshedAt")).isFalse();
    assertThat(graph(partner(), "{ordersByDay{refreshedAt}}").toString()).contains("NOT_FOUND");
  }

  @Test
  @DisplayName("FR-003: the role of the API can change nothing and sees no events")
  void readsOnly() {
    for (String sql :
        List.of(
            "begin read write; delete from marts.orders_by_day",
            "begin read write; create table marts.mine (a int)",
            "select * from raw.event",
            "set role etl_sink")) {
      assertThatThrownBy(() -> WAREHOUSE.execute("etl_api", sql)).hasMessageContaining("denied");
    }
  }

  @Test
  @DisplayName("FR-004: a query of GraphQL has pages and filters as well")
  void queriesGraph() throws Exception {
    String query =
        """
        query Days($after: String, $on: Date) {
          datasets { name refreshedAt }
          ordersByDay(limit: 2, cursor: $after) {
            items { changedOn orderCount amountCents } nextCursor
          }
          one: ordersByDay(filter: {changedOn: $on, orderStatus: "PAID", currencyCode: null}) {
            items { orderCount }
          }
        }
        """;
    JsonNode first = days(query, Map.of("on", "2026-01-05"));
    assertThat(texts(first.get("datasets"), "name")).containsExactly("orders-by-day");
    assertThat(texts(first.get("ordersByDay").get("items"), "changedOn"))
        .containsExactly("2026-01-01", "2026-01-02");
    assertThat(first.get("ordersByDay").get("items").get(1).get("amountCents").isNumber()).isTrue();
    assertThat(first.get("one").get("items").toString()).isEqualTo("[{\"orderCount\":4}]");

    JsonNode second =
        days(
            query,
            Map.of(
                "on",
                "2026-01-05",
                "after",
                first.get("ordersByDay").get("nextCursor").asString()));
    assertThat(texts(second.get("ordersByDay").get("items"), "changedOn"))
        .containsExactly("2026-01-03", "2026-01-04");
  }

  private JsonNode days(String query, Map<String, String> variables) throws Exception {
    String request =
        json.writeValueAsString(
            Map.of("query", query, "variables", variables, "operationName", "Days"));
    MvcResult result = postJson(partner(), "/v1/graphql", request).andReturn();
    assertThat(Contract.violations(result)).isEmpty();
    assertThat(body(result).has("errors")).as(body(result).toString()).isFalse();
    return body(result).get("data");
  }

  @Test
  @DisplayName("AC-003: a query of 9 levels or a costly one is refused and reaches no database")
  void refusesDeepQuery() throws Exception {
    long before = WAREHOUSE.statements("orders_by_day");
    String data = "ordersByDay{items{changedOn}}";
    String type = "ofType{".repeat(4) + "name" + "}".repeat(4);
    String nine = "{" + data + " __schema{types{fields{type{" + type + "}}}}}";
    double refused = refused("too-deep");
    assertThat(code(graph(partner(), nine))).isEqualTo("QUERY_TOO_DEEP");
    assertThat(refused("too-deep")).isEqualTo(refused + 1);
    String fields = "{items{changedOn orderStatus currencyCode orderCount amountCents}}";
    String costly =
        IntStream.range(0, 5)
            .mapToObj(i -> "a" + i + ": ordersByDay(limit: 100)" + fields)
            .collect(Collectors.joining(" ", "{", "}"));
    assertThat(code(graph(partner(), costly))).isEqualTo("QUERY_TOO_COSTLY");
    assertThat(WAREHOUSE.statements("orders_by_day")).isEqualTo(before);

    // One level less is fine.
    String eight = "{" + data + " __schema{types{fields{type{" + type.substring(7);
    assertThat(graph(partner(), eight.substring(0, eight.length() - 1) + "}}}}}").has("errors"))
        .isFalse();
    assertThat(WAREHOUSE.statements("orders_by_day")).isEqualTo(before + 1);
  }

  private double refused(String reason) {
    return Search.in(meters)
        .name("kbi.etl.data-api.rejected")
        .tag("reason", reason)
        .counters()
        .stream()
        .mapToDouble(Counter::count)
        .sum();
  }

  private static String code(JsonNode answer) {
    assertThat(answer.path("data").isEmpty()).isTrue();
    return answer.get("errors").get(0).get("extensions").get("code").asString();
  }

  @ParameterizedTest
  @CsvSource({
    "'limit: 101', INVALID_LIMIT",
    "'limit: -1', INVALID_LIMIT",
    "'cursor: \"x!\"', INVALID_REQUEST",
    "'filter: {changedOn: \"soon\"}', INVALID_FILTER"
  })
  @DisplayName("FR-004: GraphQL refuses other limits, cursors and filters as well")
  void refusesArguments(String arguments, String code) throws Exception {
    JsonNode answer = graph(partner(), "{ordersByDay(" + arguments + "){refreshedAt}}");

    assertThat(answer.get("data").get("ordersByDay").isNull()).isTrue();
    assertThat(answer.get("errors").get(0).get("extensions").get("code").asString())
        .isEqualTo(code);
  }

  @Test
  @Tag("RES-010")
  @DisplayName("AC-006: request 601 of a client within a minute is refused, not that of another")
  void limitsRate() throws Exception {
    String partner = client(unique("busy"), "dataset:orders-by-day");
    for (int i = 0; i < 600; i++) {
      int status =
          getPath(partner, "/v1/datasets/none/records").andReturn().getResponse().getStatus();
      assertThat(status).isEqualTo(404);
    }

    MvcResult refused = getPath(partner, DAYS).andExpect(status().isTooManyRequests()).andReturn();
    assertThat(Contract.responseViolations(refused)).isEmpty();
    assertThat(Integer.parseInt(refused.getResponse().getHeader("Retry-After"))).isBetween(1, 60);
    postJson(partner, "/v1/graphql", "{\"query\":\"{datasets{name}}\"}")
        .andExpect(status().isTooManyRequests());
    page(partner(), DAYS);
  }

  @Test
  @DisplayName("NFR-001: a warehouse that takes too long is told apart from a wrong request")
  void saysThatDataIsAway() throws Exception {
    AtomicBoolean isFree = new AtomicBoolean();
    CompletableFuture<Void> lock =
        CompletableFuture.runAsync(() ->
            WAREHOUSE.execute(
                "etl_dbt", "begin; lock table marts.customer_changes; select pg_sleep(4); commit"));
    await()
        .atMost(Duration.ofSeconds(3))
        .untilAsserted(() -> {
          MvcResult away =
              getPath(application(), CUSTOMERS)
                  .andExpect(status().isServiceUnavailable())
                  .andReturn();
          assertThat(Contract.responseViolations(away)).isEmpty();
          assertThat(body(away).get("code").asString()).isEqualTo("DATA_UNAVAILABLE");
          isFree.set(!lock.isDone());
        });
    assertThat(isFree).isTrue();
    postJson(application(), "/v1/graphql", "{\"query\":\"{customerChanges{refreshedAt}}\"}")
        .andExpect(status().isServiceUnavailable());
    lock.join();
    page(application(), CUSTOMERS);
  }
}
