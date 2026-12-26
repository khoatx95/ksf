package com.kbi.etl.e2e;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;

import io.restassured.http.ContentType;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Events pushed to the deployed container that takes them (PRD-018). */
class IngestionE2E {

  @Test
  @DisplayName(
      "PRD-018: a signed webhook is readable in its raw topic, a forged one changes nothing")
  void storesSignedWebhooksOnly() {
    String source = Events.register("WEBHOOK", "orders");
    String key = Stack.setting("SENDER_SIGNING_KEY");
    String body = "{\"orderId\":\"o-1\", \"status\":\"PAID\"}";
    await()
        .atMost(Duration.ofSeconds(60))
        .until(() -> Events.send(source, key, "msg-1", body).statusCode() == 202);

    assertThat(Events.send(source, "AAAA", "msg-2", body).statusCode()).isEqualTo(401);

    assertThat(Events.stored("etl.raw-orders.v1", source)).containsExactly(body);
  }

  @Test
  void takesBatchesOfKnownClients() {
    String source = Events.register("CLICKSTREAM", "web-clicks");

    given()
        .contentType(ContentType.JSON)
        .header("X-Api-Key", Stack.setting("SENDER_KEY"))
        .body("[{\"id\":\"1\"},{\"id\":\"2\"}]")
        .post(Stack.setting("INGEST_URL") + "/v1/events/clickstream/" + source)
        .then()
        .statusCode(202)
        .body("accepted", equalTo(2));
  }
}
