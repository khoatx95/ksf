package com.kbi.etl.e2e;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The PRD-015 workflow against the deployed image, with tokens of the real single sign-on provider
 * (scripts/test-deployed.py).
 */
class SourcesE2E {

  private static String administrator = "";
  private static String operator = "";
  private static String reader = "";

  @BeforeAll
  static void signIn() {
    RestAssured.baseURI = setting("BASE_URL");
    administrator = token("ADMIN");
    operator = token("OPERATOR");
    reader = token("USER");
  }

  @Test
  void sourceIsVersionedAndAudited() {
    String name = "e2e-x" + UUID.randomUUID().toString().substring(0, 12).replace("-", "");
    as(administrator)
        .contentType(ContentType.JSON)
        .body("{\"name\":\"" + name + "\",\"definition\":" + definition("0 * * * *", true) + "}")
        .post("/v1/sources")
        .then()
        .statusCode(201)
        .body("version", equalTo(1));
    as(administrator)
        .contentType(ContentType.JSON)
        .body("{\"version\":1,\"definition\":" + definition("30 * * * *", false) + "}")
        .put("/v1/sources/{name}", name)
        .then()
        .statusCode(200)
        .body("version", equalTo(2));

    as(reader)
        .get("/v1/sources/{name}", name)
        .then()
        .statusCode(200)
        .body("definition.schedule", equalTo("30 * * * *"));
    as(reader)
        .get("/v1/sources/{name}/versions/1", name)
        .then()
        .statusCode(200)
        .body("definition.schedule", equalTo("0 * * * *"));
    as(administrator)
        .get("/v1/audit-events?limit=100")
        .then()
        .statusCode(200)
        .body("items.target", hasItem("source/" + name + "/2"));
  }

  @Test
  void readersChangeNothingAndUnlistedHostsAreRefused() {
    String body = "{\"name\":\"e2e-refused\",\"definition\":" + definition("0 * * * *", true) + "}";
    as(reader).contentType(ContentType.JSON).body(body).post("/v1/sources").then().statusCode(403);
    as(administrator)
        .contentType(ContentType.JSON)
        .body(body.replace("api.github.com", "169.254.169.254"))
        .post("/v1/sources")
        .then()
        .statusCode(400)
        .body("code", equalTo("ENDPOINT_REFUSED"));
  }

  @Test
  void requestWithoutTokenIsRefused() {
    given().get("/v1/sources").then().statusCode(401);
    assertThat(given().get("/actuator/health").statusCode()).isEqualTo(200);
  }

  @Test
  void signsInToVaultOfTheStack() {
    // Nothing is stored there: the answer shows that the sign-in and the policy work.
    String name = "e2e-v" + UUID.randomUUID().toString().substring(0, 12).replace("-", "");
    String definition =
        definition("0 * * * *", true).replace("{", "{\"credentialPath\":\"etl/sources/none\",");
    as(administrator)
        .contentType(ContentType.JSON)
        .body("{\"name\":\"" + name + "\",\"definition\":" + definition + "}")
        .post("/v1/sources")
        .then()
        .statusCode(201);
    as(operator)
        .get("/v1/sources/{name}/credential", name)
        .then()
        .statusCode(503)
        .body("detail", equalTo("Vault has no such credential"));
  }

  private static String definition(String schedule, boolean enabled) {
    String json =
        """
        {"type":"REST_API","endpoint":"https://api.github.com/repos/x/y/issues","dataset":"issues",
          "schedule":"%s","owner":"data-team@example.com","classification":"INTERNAL",
          "enabled":%s}
        """
            .formatted(schedule, enabled);
    return json;
  }

  private static RequestSpecification as(String token) {
    return given().auth().oauth2(token);
  }

  private static String setting(String name) {
    return Objects.requireNonNull(System.getenv("ETL_E2E_" + name), name);
  }

  private static String token(String caller) {
    return given()
        .contentType(ContentType.URLENC)
        .formParam("grant_type", "client_credentials")
        .formParam("client_id", setting(caller + "_CLIENT_ID"))
        .formParam("client_secret", setting(caller + "_CLIENT_SECRET"))
        .post(setting("TOKEN_URL"))
        .then()
        .statusCode(200)
        .extract()
        .path("access_token");
  }
}
