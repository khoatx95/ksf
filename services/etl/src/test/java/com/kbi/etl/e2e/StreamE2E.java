package com.kbi.etl.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;

import io.restassured.http.ContentType;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Events that the deployed stream processor cleans or sets aside (PRD-019). */
class StreamE2E {

  private static final String CLEAN = "etl.clean-orders.v1";

  private static String order(String status) {
    return "{\"orderId\":\"o-1\",\"status\":\""
        + status
        + "\",\"amountCents\":5,\"currency\":\"EUR\","
        + "\"occurredAt\":\"2026-12-26T10:30:00+01:00\"}";
  }

  @Test
  @DisplayName(
      "PRD-019: a repeated event is clean once, and an invalid one is corrected and replayed")
  void cleansEventsAndReplaysCorrectedOnes() {
    String source = Events.register("WEBHOOK", "orders");
    String key = Stack.setting("SENDER_SIGNING_KEY");
    await()
        .atMost(Duration.ofSeconds(60))
        .until(() -> Events.send(source, key, "e-1", order("PLACED")).statusCode() == 202);
    Events.send(source, key, "e-1", order("PLACED")).then().statusCode(202);
    Events.send(source, key, "e-2", order("PIAD")).then().statusCode(202);

    String letters = Stack.setting("STREAM_URL") + "/v1/dead-letters/orders";
    String operator = Stack.token("OPERATOR");
    Number offset =
        await()
            .atMost(Duration.ofSeconds(60))
            .until(
                () ->
                    Stack.as(operator)
                        .get(letters + "?limit=100")
                        .then()
                        .statusCode(200)
                        .extract()
                        .path("items.find { it.source == '" + source + "' }.offset"),
                Objects::nonNull);
    Stack.as(operator)
        .contentType(ContentType.JSON)
        .body("{\"letters\":[{\"offset\":" + offset + ",\"event\":" + order("PAID") + "}]}")
        .post(letters + "/replays")
        .then()
        .statusCode(200)
        .body("outcomes[0].status", equalTo("REPLAYED"));

    List<String> clean =
        await()
            .atMost(Duration.ofSeconds(60))
            .until(() -> Events.stored(CLEAN, source), events -> events.size() >= 2);
    assertThat(clean).hasSize(2);
    assertThat(clean.get(0)).contains("\"status\":\"PLACED\"", "2026-12-26T09:30:00Z");
    assertThat(clean.get(1)).contains("\"status\":\"PAID\"", "\"id\":\"e-2\"");
  }
}
