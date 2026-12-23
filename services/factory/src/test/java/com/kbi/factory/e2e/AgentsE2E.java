package com.kbi.factory.e2e;

import static io.restassured.RestAssured.given;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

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
 * The PRD-004 agent access against the deployed image and its own single sign-on provider, over
 * real HTTP (scripts/test-deployed.py). What an agent does with its token is tested against
 * Keycloak in McpKeycloakIT: it needs a person in a browser.
 */
class AgentsE2E {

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
  void preparesAgentAccessAndTellsAnAgentWhereToSignIn() {
    String project = project();
    String server = "/mcp/projects/" + project;

    signedIn()
        .put("/v1/projects/{id}/agent-access", project)
        .then()
        .statusCode(200)
        .body("clientId", equalTo("factory-agent"))
        .body("scope", equalTo("project:" + project));
    // A token of the REST API is none for the MCP server.
    signedIn()
        .contentType(ContentType.JSON)
        .body("{}")
        .post(server)
        .then()
        .statusCode(401)
        .header("WWW-Authenticate", containsString("resource_metadata="));
    given()
        .get("/.well-known/oauth-protected-resource" + server)
        .then()
        .statusCode(200)
        .body("scopes_supported", hasItem("project:" + project));
  }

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
