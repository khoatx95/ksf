package com.kbi.etl.e2e;

import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The extractor of PRD-017 in its own container of the deployed image. */
class ExtractionE2E {

  private static String administrator = "";
  private static String operator = "";

  @BeforeAll
  static void signIn() {
    RestAssured.baseURI = Stack.setting("BASE_URL");
    administrator = Stack.token("ADMIN");
    operator = Stack.token("OPERATOR");
  }

  @Test
  void refusesSourceWithoutSchema() {
    String name = "e2e-x" + UUID.randomUUID().toString().substring(0, 12).replace("-", "");
    String source =
        """
        {"name":"%s","definition":{"type":"REST_API","endpoint":"https://api.github.com/zen",
          "dataset":"e2e","owner":"e2e","classification":"PUBLIC","enabled":true}}
        """
            .formatted(name);
    Stack.as(administrator)
        .contentType(ContentType.JSON)
        .body(source)
        .post("/v1/sources")
        .then()
        .statusCode(201);
    String run =
        Stack.as(operator)
            .contentType(ContentType.JSON)
            .body("{}")
            .post("/v1/jobs/{name}/runs", "extract-" + name)
            .then()
            .statusCode(201)
            .extract()
            .path("id");
    // Only the container of the extractor takes the runs of sources.
    await()
        .atMost(Duration.ofSeconds(60))
        .untilAsserted(() ->
            Stack.as(operator)
                .get("/v1/runs/{id}", run)
                .then()
                .body("run.state", equalTo("FAILED"))
                .body("run.failure", equalTo("The source has no schema")));
  }
}
