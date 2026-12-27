package com.kbi.etl.e2e;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** How people sign in to the deployed stack, all with their account in the directory (PRD-026). */
final class People {

  private static final String BOARDS = Stack.setting("TRANSFORM_URL") + "/boards/";
  private static final Pattern FORM = Pattern.compile("action=\"([^\"]+)\"");

  private People() {}

  /** The session of a person at the dashboards; empty when Metabase refuses the sign-in. */
  static Optional<String> dashboards(String person, String password) {
    Response answer =
        given()
            .contentType(ContentType.JSON)
            .body(Map.of("username", person, "password", password))
            .post(Stack.setting("METABASE_URL") + "/api/session");
    return answer.statusCode() == 200 ? Optional.of(answer.path("id")) : Optional.empty();
  }

  /** A token for the live boards, as a browser gets it; empty when Keycloak refuses the sign-in. */
  static Optional<String> boards(String person, String password) {
    String realm = Stack.setting("KEYCLOAK_URL") + "/protocol/openid-connect";
    String verifier = "v".repeat(43);
    Response page =
        given()
            .queryParam("client_id", "etl-boards")
            .queryParam("response_type", "code")
            .queryParam("scope", "openid")
            .queryParam("redirect_uri", BOARDS)
            .queryParam("state", "state")
            .queryParam("code_challenge", challenge(verifier))
            .queryParam("code_challenge_method", "S256")
            .get(realm + "/auth");
    page.then().statusCode(200);
    Matcher form = FORM.matcher(page.asString());
    assertThat(form.find()).isTrue();
    Response signedIn =
        given()
            .urlEncodingEnabled(false)
            .redirects()
            .follow(false)
            .cookies(page.getCookies())
            .contentType(ContentType.URLENC)
            .body("username=" + person + "&password=" + password)
            .post(form.group(1).replace("&amp;", "&"));
    if (signedIn.statusCode() != 302) {
      return Optional.empty();
    }
    String address = signedIn.getHeader("Location");
    assertThat(address).startsWith(BOARDS);
    return Optional.of(
        given()
            .contentType(ContentType.URLENC)
            .formParam("grant_type", "authorization_code")
            .formParam("client_id", "etl-boards")
            .formParam("redirect_uri", BOARDS)
            .formParam("code", address.replaceFirst(".*[?&]code=", "").replaceFirst("&.*", ""))
            .formParam("code_verifier", verifier)
            .post(realm + "/token")
            .then()
            .statusCode(200)
            .extract()
            .path("access_token"));
  }

  private static String challenge(String verifier) {
    try {
      return Base64.getUrlEncoder()
          .withoutPadding()
          .encodeToString(
              MessageDigest.getInstance("SHA-256")
                  .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Takes the person out of the group whose members can sign in. */
  static void disable(String person) {
    String directory = Stack.setting("DIRECTORY_URL");
    String token =
        given()
            .contentType(ContentType.JSON)
            .body(Map.of("username", "admin", "password", Stack.setting("DIRECTORY_PASSWORD")))
            .post(directory + "/auth/simple/login")
            .then()
            .statusCode(200)
            .extract()
            .path("token");
    int group =
        asked(token, "{groups{id displayName}}")
            .path("data.groups.find { it.displayName == 'people' }.id");
    asked(
            token,
            "mutation{removeUserFromGroup(userId:\"%s\",groupId:%d){ok}}".formatted(person, group))
        .then()
        .body("errors", nullValue());
  }

  private static Response asked(String token, String query) {
    Response answer =
        Stack.as(token)
            .contentType(ContentType.JSON)
            .body(Map.of("query", query))
            .post(Stack.setting("DIRECTORY_URL") + "/api/graphql");
    answer.then().statusCode(200);
    return answer;
  }
}
