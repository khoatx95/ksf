package com.kbi.factory.e2e;

import static io.restassured.RestAssured.given;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The PRD-002 input workflow against the deployed image, over real HTTP (scripts/test-deployed.py).
 */
class InputsE2E {

  private static final String MARKDOWN = "text/markdown;charset=UTF-8";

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
  void submittedInputsAreVersionedAndReadBackByteForByte() {
    String id = project();
    byte[] first = "# Input\n\nPayments – 支払い\n".getBytes(UTF_8);

    submit(id, first).then().statusCode(201).body("version", equalTo(1));
    submit(id, "# Changed\n".getBytes(UTF_8)).then().statusCode(201).body("version", equalTo(2));

    assertThat(
            signedIn()
                .get("/v1/projects/{id}/inputs/1", id)
                .then()
                .statusCode(200)
                .extract()
                .asByteArray())
        .isEqualTo(first);
  }

  @Test
  void inputAboveOneMebibyteIsRefused() {
    String id = project();

    submit(id, "x".repeat(2 << 20).getBytes(UTF_8)).then().statusCode(413);

    signedIn().get("/v1/projects/{id}/inputs", id).then().body("items.size()", equalTo(0));
  }

  /** A project in which the caller administers and develops. */
  private static String project() {
    String id =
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
        .put("/v1/projects/{id}/members", id)
        .then()
        .statusCode(200);
    return id;
  }

  private static Response submit(String project, byte[] text) {
    return signedIn().contentType(MARKDOWN).body(text).post("/v1/projects/{id}/inputs", project);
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
