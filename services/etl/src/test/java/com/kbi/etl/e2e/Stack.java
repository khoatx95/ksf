package com.kbi.etl.e2e;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import java.util.Objects;

/** How the tests of the deployed image reach it and sign in. */
final class Stack {

  private Stack() {}

  static RequestSpecification as(String token) {
    return given().auth().oauth2(token);
  }

  static String setting(String name) {
    return Objects.requireNonNull(System.getenv("ETL_E2E_" + name), name);
  }

  static String token(String caller) {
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
