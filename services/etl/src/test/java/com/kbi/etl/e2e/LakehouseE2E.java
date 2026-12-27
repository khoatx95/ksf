package com.kbi.etl.e2e;

import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.oneOf;

import io.restassured.http.ContentType;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Events that the deployed lakehouse turns into tables, with each of its engines (PRD-021). */
class LakehouseE2E {

  private static final String ORDER =
      "{\"orderId\":\"o-1\",\"status\":\"PAID\",\"amountCents\":5,\"currency\":\"EUR\","
          + "\"occurredAt\":\"2026-12-26T10:30:00+01:00\"}";
  private static final String SHIPMENT =
      "{\"shipmentId\":\"s-1\",\"orderId\":\"o-1\",\"state\":\"DELIVERED\","
          + "\"occurredAt\":\"2026-12-26T10:30:00Z\"}";

  /** Runs the job of the dataset; the first call creates it. */
  private static void transform(String dataset) {
    String job = Stack.setting("BASE_URL") + "/v1/jobs/transform-" + dataset;
    Stack.as(Stack.token("ADMIN"))
        .contentType(ContentType.JSON)
        .body(
            "{\"version\":0,\"kind\":\"TRANSFORM\",\"enabled\":true,\"options\":{\"dataset\":\""
                + dataset
                + "\"}}")
        .put(job)
        .then()
        .statusCode(oneOf(200, 409));
    String operator = Stack.token("OPERATOR");
    String run =
        Stack.as(operator)
            .contentType(ContentType.JSON)
            .body("{}")
            .post(job + "/runs")
            .then()
            .statusCode(201)
            .extract()
            .path("id");
    await()
        .atMost(Duration.ofMinutes(2))
        .untilAsserted(() ->
            Stack.as(operator)
                .get(Stack.setting("BASE_URL") + "/v1/runs/" + run)
                .then()
                .statusCode(200)
                .body("run.state", equalTo("COMPLETED")));
  }

  @ParameterizedTest
  @CsvSource({"orders, order-totals", "shipments, shipment-states"})
  @DisplayName("PRD-021: events are in a gold table soon, made by the worker and by Spark")
  void makesTables(String dataset, String table) {
    make(dataset, table);
  }

  /** Sends an event and waits until it is in the gold table. */
  static void make(String dataset, String table) {
    String source = Events.register("WEBHOOK", dataset);
    String key = Stack.setting("SENDER_SIGNING_KEY");
    String event = dataset.equals("orders") ? ORDER : SHIPMENT;
    await()
        .atMost(Duration.ofSeconds(60))
        .until(() -> Events.send(source, key, "e-1", event).statusCode() == 202);

    String gold = Stack.setting("TRANSFORM_URL") + "/v1/tables/gold";
    // Events are put into the lake every two minutes.
    await()
        .atMost(Duration.ofMinutes(5))
        .pollInterval(Duration.ofSeconds(10))
        .untilAsserted(() -> {
          transform(dataset);
          Stack.as(Stack.token("USER"))
              .get(gold + "?limit=100")
              .then()
              .statusCode(200)
              .body("items.find { it.name == '" + table + "' }.rows", greaterThanOrEqualTo(1));
        });
  }
}
