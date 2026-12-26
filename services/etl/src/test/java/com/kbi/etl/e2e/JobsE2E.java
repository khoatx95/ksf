package com.kbi.etl.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The orchestrator of PRD-016 in the deployed image, with its default intervals. */
class JobsE2E {

  private static String administrator = "";
  private static String operator = "";

  @BeforeAll
  static void signIn() {
    RestAssured.baseURI = Stack.setting("BASE_URL");
    administrator = Stack.token("ADMIN");
    operator = Stack.token("OPERATOR");
  }

  private static String job(String more) {
    String name = "e2e-x" + UUID.randomUUID().toString().substring(0, 12).replace("-", "");
    Stack.as(administrator)
        .contentType(ContentType.JSON)
        .body("{\"version\":0,\"kind\":\"PROBE\",\"enabled\":true," + more + "}")
        .put("/v1/jobs/{name}", name)
        .then()
        .statusCode(200);
    return name;
  }

  @Test
  void runsJobInSteps() {
    String name = job("\"options\":{\"steps\":\"3\"}");
    String run =
        Stack.as(operator)
            .contentType(ContentType.JSON)
            .body("{}")
            .post("/v1/jobs/{name}/runs", name)
            .then()
            .statusCode(201)
            .extract()
            .path("id");
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() ->
            Stack.as(operator)
                .get("/v1/runs/{id}", run)
                .then()
                .statusCode(200)
                .body("run.state", equalTo("COMPLETED"))
                .body("run.committedSteps", equalTo(3)));
  }

  @Test
  @DisplayName("AC-001: a job scheduled each minute starts within 60 seconds of its time")
  void startsScheduledJobInTime() {
    String name = job("\"schedule\":\"* * * * *\"");
    await()
        .atMost(Duration.ofSeconds(130))
        .pollInterval(Duration.ofSeconds(1))
        .untilAsserted(() ->
            Stack.as(operator)
                .get("/v1/jobs/{name}/runs", name)
                .then()
                .statusCode(200)
                .body("items.state", hasItem("COMPLETED")));
    ExtractableResponse<Response> runs =
        Stack.as(operator).get("/v1/jobs/{name}/runs", name).then().extract();
    Instant scheduled =
        Instant.parse(runs.path("items.find { it.state == 'COMPLETED' }.scheduledFor"));
    Instant started = Instant.parse(runs.path("items.find { it.state == 'COMPLETED' }.startedAt"));
    assertThat(Duration.between(scheduled, started))
        .isBetween(Duration.ZERO, Duration.ofSeconds(60));
  }
}
