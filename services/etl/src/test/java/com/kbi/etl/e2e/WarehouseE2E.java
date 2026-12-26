package com.kbi.etl.e2e;

import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.oneOf;

import io.restassured.http.ContentType;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The marts that the deployed dbt builds in the deployed warehouse (PRD-022). */
class WarehouseE2E {

  @Test
  @DisplayName("PRD-022: the job loads the gold tables, builds the marts and passes their tests")
  void buildsMarts() {
    build();
  }

  /** Has the marts built and waits until they are there. */
  static void build() {
    String job = Stack.setting("BASE_URL") + "/v1/jobs/build-marts";
    Stack.as(Stack.token("ADMIN"))
        .contentType(ContentType.JSON)
        .body(
            "{\"version\":0,\"kind\":\"MARTS\",\"enabled\":true,\"schedule\":\"20 * * * *\","
                + "\"options\":{}}")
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
        .atMost(Duration.ofMinutes(3))
        .untilAsserted(() ->
            Stack.as(operator)
                .get(Stack.setting("BASE_URL") + "/v1/runs/" + run)
                .then()
                .statusCode(200)
                .body("run.state", equalTo("COMPLETED")));
  }
}
