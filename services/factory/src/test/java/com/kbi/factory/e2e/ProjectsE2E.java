package com.kbi.factory.e2e;

import static io.restassured.RestAssured.given;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The PRD-001 workflow against the deployed image, with tokens of the real single sign-on provider
 * (scripts/test-deployed.py).
 */
class ProjectsE2E {

  private static String administrator = "";
  private static String colleague = "";

  @BeforeAll
  static void signIn() {
    RestAssured.baseURI = setting("BASE_URL");
    administrator = token("ADMIN");
    colleague = token("USER");
  }

  @Test
  void projectIsVisibleToItsMembersOnly() {
    String name = "e2e " + UUID.randomUUID().toString().substring(0, 12);
    String id =
        as(administrator)
            .contentType(ContentType.JSON)
            .body("{\"name\":\"" + name + "\",\"requiresSecondApprover\":true}")
            .post("/v1/projects")
            .then()
            .statusCode(201)
            .body("requiresSecondApprover", equalTo(true))
            .body("members", hasSize(1))
            .extract()
            .path("id");

    as(colleague).get("/v1/projects/{id}", id).then().statusCode(404);

    as(administrator)
        .contentType(ContentType.JSON)
        .body(
            "{\"version\":0,\"members\":[{\"subject\":\""
                + subject(administrator)
                + "\",\"roles\":[\"ADMINISTRATOR\"]},{\"subject\":\""
                + subject(colleague)
                + "\",\"roles\":[\"DEVELOPER\"]}]}")
        .put("/v1/projects/{id}/members", id)
        .then()
        .statusCode(200)
        .body("version", equalTo(1));

    as(colleague).get("/v1/projects/{id}", id).then().statusCode(200).body("name", equalTo(name));
    as(colleague).get("/v1/projects").then().statusCode(200).body("items.name", hasItem(name));
    as(colleague)
        .contentType(ContentType.JSON)
        .body("{\"version\":1,\"requiresSecondApprover\":false}")
        .patch("/v1/projects/{id}", id)
        .then()
        .statusCode(403);
  }

  @Test
  void anySignedInPersonCreatesProjectAndAdministersIt() {
    as(colleague)
        .contentType(ContentType.JSON)
        .body("{\"name\":\"e2e " + UUID.randomUUID().toString().substring(0, 12) + "\"}")
        .post("/v1/projects")
        .then()
        .statusCode(201)
        .body("members.subject", hasItem(subject(colleague)));
  }

  @Test
  void requestWithoutTokenIsRefused() {
    given().get("/v1/projects").then().statusCode(401);
    assertThat(given().get("/actuator/health").statusCode()).isEqualTo(200);
  }

  private static RequestSpecification as(String token) {
    return given().auth().oauth2(token);
  }

  private static String setting(String name) {
    return Objects.requireNonNull(System.getenv("FACTORY_E2E_" + name), name);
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

  private static String subject(String token) {
    String claims =
        new String(
            Base64.getUrlDecoder()
                .decode(token.substring(token.indexOf('.') + 1, token.lastIndexOf('.'))),
            UTF_8);
    return JsonPath.from(claims).getString("sub");
  }
}
