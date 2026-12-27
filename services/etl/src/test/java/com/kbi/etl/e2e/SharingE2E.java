package com.kbi.etl.e2e;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Dashboards, notebooks, live boards and shares of the deployed containers (PRD-026). */
class SharingE2E {

  private static final String ANALYST = "e2e-analyst";
  private static final String LEAVER = "e2e-leaver";
  private static final String BOARD = Stack.setting("TRANSFORM_URL") + "/v1/live-boards/orders";
  private static final String SHARES = Stack.setting("TRANSFORM_URL") + "/v1/shares";
  private static final String SHARE = "pretend-partner-orders";
  private static final String RECORDS =
      Stack.setting("DATA_API_URL") + "/v1/datasets/orders-by-day/records";

  private static String sendOrder() {
    String source = Events.register("WEBHOOK", "orders");
    String order =
        "{\"orderId\":\"o-9\",\"status\":\"PAID\",\"amountCents\":1250,\"currency\":\"EUR\","
            + "\"occurredAt\":\"2026-12-26T10:30:00Z\"}";
    await()
        .atMost(Duration.ofSeconds(60))
        .until(() ->
            Events.send(source, Stack.setting("SENDER_SIGNING_KEY"), "e-1", order).statusCode()
                == 202);
    return source;
  }

  @Test
  @DisplayName("AC-001: a dashboard and the notebook show a person the same figures")
  void showsSameFigures() throws SQLException {
    LakehouseE2E.make("orders", "order-totals");
    WarehouseE2E.build();
    String password = Stack.setting("ANALYST_PASSWORD");
    String session = People.dashboards(ANALYST, password).orElseThrow();
    int card =
        metabase(session)
            .get(Stack.setting("METABASE_URL") + "/api/dashboard/" + dashboard(session))
            .then()
            .statusCode(200)
            .extract()
            .path("dashcards.find { it.card.name == 'Gross revenue' }.card_id");

    Response shown =
        metabase(session).post(Stack.setting("METABASE_URL") + "/api/card/" + card + "/query");
    shown.then().statusCode(202).body("status", equalTo("completed"));
    List<List<Object>> rows = shown.path("data.rows");
    assertThat(rows).isNotEmpty();
    assertThat(rows.stream().map(row -> new BigDecimal(row.get(1).toString()).setScale(2)).toList())
        .isEqualTo(inNotebook(password));
  }

  private static RequestSpecification metabase(String session) {
    return given().header("X-Metabase-Session", session).contentType(ContentType.JSON).body("{}");
  }

  private static int dashboard(String session) {
    return metabase(session)
        .get(Stack.setting("METABASE_URL") + "/api/dashboard")
        .then()
        .statusCode(200)
        .extract()
        .path("find { it.name == 'Business metrics' }.id");
  }

  /** What the notebook reads, in the currency that the dashboard shows at first. */
  private static List<BigDecimal> inNotebook(String password) throws SQLException {
    List<List<String>> cells =
        JsonPath.from(Path.of("notebooks", "business-metrics.ipynb").toFile())
            .getList("cells.source");
    String cell =
        cells.stream()
            .map(lines -> String.join("", lines))
            .filter(text -> text.startsWith("METRICS"))
            .findFirst()
            .orElseThrow();
    List<BigDecimal> figures = new ArrayList<>();
    try (Connection warehouse =
            DriverManager.getConnection(
                "jdbc:postgresql://127.0.0.1:" + Stack.setting("WAREHOUSE_PORT") + "/warehouse",
                ANALYST,
                password);
        Statement statement = warehouse.createStatement();
        ResultSet rows = statement.executeQuery(cell.split("\"\"\"", -1)[1])) {
      while (rows.next()) {
        if ("EUR".equals(rows.getString("currency_code"))) {
          figures.add(rows.getBigDecimal("metric_value").setScale(2));
        }
      }
    }
    return figures;
  }

  @Test
  @DisplayName("AC-001: a dashboard cannot read raw data")
  void keepsRawDataFromDashboards() {
    String session = People.dashboards(ANALYST, Stack.setting("ANALYST_PASSWORD")).orElseThrow();
    int database =
        metabase(session)
            .get(Stack.setting("METABASE_URL") + "/api/database")
            .then()
            .statusCode(200)
            .extract()
            .path("data.find { it.name == 'Warehouse' }.id");

    given()
        .header("X-Metabase-Session", session)
        .contentType(ContentType.JSON)
        .body(
            Map.of(
                "type",
                "native",
                "database",
                database,
                "native",
                Map.of("query", "select * from raw.event")))
        .post(Stack.setting("METABASE_URL") + "/api/dataset")
        .then()
        .body("status", equalTo("failed"))
        .body("error", containsString("permission denied"));
  }

  @Test
  @DisplayName("AC-001: a person disabled in the directory can sign in nowhere")
  void locksOutDisabledPerson() {
    String password = Stack.setting("LEAVER_PASSWORD");
    assertThat(People.dashboards(LEAVER, password)).isPresent();
    assertThat(People.boards(LEAVER, password)).isPresent();

    People.disable(LEAVER);

    assertThat(People.dashboards(LEAVER, password)).isEmpty();
    assertThat(People.boards(LEAVER, password)).isEmpty();
    // The directory still works for the others.
    assertThat(People.boards(ANALYST, Stack.setting("ANALYST_PASSWORD"))).isPresent();
  }

  @Test
  @DisplayName("AC-002: a person sees an event on the live board within 10 seconds")
  void showsEventOnBoard() {
    given()
        .get(Stack.setting("TRANSFORM_URL") + "/boards/")
        .then()
        .statusCode(200)
        .body(containsString("Live board"));
    given()
        .get(Stack.setting("TRANSFORM_URL") + "/boards/settings")
        .then()
        .statusCode(200)
        .body("issuer", equalTo(Stack.setting("KEYCLOAK_URL")));

    String person = People.boards(ANALYST, Stack.setting("ANALYST_PASSWORD")).orElseThrow();
    Instant sent = Instant.now().minusSeconds(1);
    sendOrder();

    await()
        .atMost(Duration.ofSeconds(10))
        .pollInterval(Duration.ofMillis(500))
        .untilAsserted(() -> {
          Response board = Stack.as(person).get(BOARD);
          board.then().statusCode(200).body("latestEventAt", notNullValue());
          assertThat(Instant.parse(board.path("latestEventAt"))).isAfter(sent);
        });
  }

  /** The share of the repository ends one day; then its recipient must have no access at all. */
  @Test
  @DisplayName("AC-005: a recipient reads until its share is revoked, and the owner sees what")
  void endsShare() {
    String operator = Stack.token("OPERATOR");
    boolean isActive =
        Stack.as(operator)
            .get(SHARES)
            .then()
            .statusCode(200)
            .extract()
            .path("items.find { it.name == '" + SHARE + "' }.isActive");
    if (isActive) {
      await()
          .atMost(Duration.ofMinutes(3))
          .pollInterval(Duration.ofSeconds(5))
          .until(() -> records() == 200);
      Stack.as(operator)
          .get(SHARES + "/" + SHARE + "/accesses")
          .then()
          .statusCode(200)
          .body("items[0].dataset", equalTo("orders-by-day"));

      Stack.as(Stack.token("ADMIN"))
          .post(SHARES + "/" + SHARE + "/revocations")
          .then()
          .statusCode(200)
          .body("isActive", equalTo(false));
    }

    assertThat(records()).isEqualTo(404);
  }

  private static int records() {
    return given().auth().oauth2(Stack.token("PRETEND_PARTNER")).get(RECORDS).statusCode();
  }
}
