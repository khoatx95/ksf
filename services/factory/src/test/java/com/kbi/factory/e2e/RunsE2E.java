package com.kbi.factory.e2e;

import static io.restassured.RestAssured.given;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.Matchers.equalTo;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The PRD-003 run workflow against the deployed image, over real HTTP (scripts/test-deployed.py).
 */
class RunsE2E {

  private static String developer = "";

  @BeforeAll
  static void signIn() {
    RestAssured.baseURI = setting("BASE_URL");
    developer =
        given()
            .contentType(ContentType.URLENC)
            .formParam("grant_type", "client_credentials")
            .formParam("client_id", setting("ADMIN_CLIENT_ID"))
            .formParam("client_secret", setting("ADMIN_CLIENT_SECRET"))
            .post(setting("TOKEN_URL"))
            .then()
            .statusCode(200)
            .extract()
            .path("access_token");
  }

  @Test
  void startedRunWaitsForAnAgentAndCanBeStopped() {
    String project =
        signedIn()
            .contentType(ContentType.JSON)
            .body("{\"name\":\"e2e " + UUID.randomUUID().toString().substring(0, 12) + "\"}")
            .post("/v1/projects")
            .then()
            .statusCode(201)
            .extract()
            .path("id");
    signedIn()
        .contentType(ContentType.JSON)
        .body(
            "{\"version\":0,\"members\":[{\"subject\":\""
                + subject()
                + "\",\"roles\":[\"ADMINISTRATOR\",\"DEVELOPER\"]}]}")
        .put("/v1/projects/{id}/members", project)
        .then()
        .statusCode(200);
    signedIn()
        .contentType("text/markdown;charset=UTF-8")
        .body("# Input\n".getBytes(UTF_8))
        .post("/v1/projects/{id}/inputs", project)
        .then()
        .statusCode(201);

    String run =
        signedIn()
            .contentType(ContentType.JSON)
            .body("{\"inputVersion\":1}")
            .post("/v1/projects/{id}/runs", project)
            .then()
            .statusCode(201)
            .body("state", equalTo("WAITING_FOR_AGENT"))
            .extract()
            .path("id");
    signedIn()
        .post("/v1/projects/{id}/runs/{run}/stop", project, run)
        .then()
        .statusCode(200)
        .body("state", equalTo("STOPPED"));
    signedIn()
        .get("/v1/projects/{id}/runs/{run}/history", project, run)
        .then()
        .statusCode(200)
        .body("items.event", equalTo(List.of("START", "STOP")));
  }

  private static RequestSpecification signedIn() {
    return given().auth().oauth2(developer);
  }

  private static String setting(String name) {
    return Objects.requireNonNull(System.getenv("FACTORY_E2E_" + name), name);
  }

  private static String subject() {
    String claims =
        new String(
            Base64.getUrlDecoder()
                .decode(
                    developer.substring(developer.indexOf('.') + 1, developer.lastIndexOf('.'))),
            UTF_8);
    return JsonPath.from(claims).getString("sub");
  }
}
