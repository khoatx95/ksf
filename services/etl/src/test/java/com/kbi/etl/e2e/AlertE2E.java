package com.kbi.etl.e2e;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The way of an alert from the service over Prometheus and Alertmanager to a mailbox (PRD-023). */
class AlertE2E {

  private static final String DATASET = "nothing-has-this-name";

  private static String administrator = "";
  private static String operator = "";

  @BeforeAll
  static void signIn() {
    RestAssured.baseURI = Stack.setting("BASE_URL");
    administrator = Stack.token("ADMIN");
    operator = Stack.token("OPERATOR");
  }

  private static void save(String job, int version, boolean enabled) {
    Stack.as(administrator)
        .contentType(ContentType.JSON)
        .body(
            ("{\"version\":%d,\"kind\":\"TRANSFORM\",\"enabled\":%b,"
                    + "\"options\":{\"dataset\":\"%s\"}}")
                .formatted(version, enabled, DATASET))
        .put("/v1/jobs/{name}", job)
        .then()
        .statusCode(200);
  }

  private static void mailed(String subject) {
    await()
        .atMost(Duration.ofMinutes(6))
        .pollInterval(Duration.ofSeconds(2))
        .untilAsserted(() ->
            given()
                .baseUri(Stack.setting("MAILPIT_URL"))
                .queryParam("query", "subject:\"" + subject + "\" to:etl@owners.kbi.example")
                .get("/api/v1/search")
                .then()
                .statusCode(200)
                .body("messages_count", greaterThan(0)));
  }

  @Test
  @DisplayName("AC-002: within 5 minutes the owner has a mail, and one when it is over")
  void mailsOwner() {
    String job = "transform-x" + UUID.randomUUID().toString().substring(0, 8);
    save(job, 0, true);
    Stack.as(operator)
        .contentType(ContentType.JSON)
        .body("{}")
        .post("/v1/jobs/{name}/runs", job)
        .then()
        .statusCode(201);
    await()
        .atMost(Duration.ofMinutes(2))
        .pollInterval(Duration.ofSeconds(1))
        .untilAsserted(() ->
            Stack.as(operator)
                .get("/v1/jobs/{name}/runs", job)
                .then()
                .body("items[0].state", equalTo("FAILED")));
    Instant failed = Instant.now();

    mailed("[Alert] EtlJobFailed: " + DATASET);
    assertThat(Duration.between(failed, Instant.now())).isLessThan(Duration.ofMinutes(5));

    save(job, 1, false);
    mailed("[Resolved] EtlJobFailed: " + DATASET);
  }
}
