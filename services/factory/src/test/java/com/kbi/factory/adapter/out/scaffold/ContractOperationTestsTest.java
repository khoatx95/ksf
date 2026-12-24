package com.kbi.factory.adapter.out.scaffold;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** One request for each operation of a contract, with values that fit its schemas. */
class ContractOperationTestsTest {

  private static final String CONTRACT =
      """
      openapi: 3.0.3
      info: {title: shop, version: "1"}
      servers:
        - url: https://shop.example.com/api/
      security:
        - oauth: ["orders:read"]
      paths:
        /reports:
          get:
            security: []
            parameters:
              - {name: from, in: query, required: true, schema: {type: string, format: date}}
              - {name: sort, in: query, schema: {type: string}}
            responses:
              "200": {description: ok}
        /orders/{id}:
          parameters:
            - {$ref: "#/components/parameters/Id"}
          delete:
            responses:
              "204": {description: gone}
          put:
            parameters:
              - {name: If-Match, in: header, required: true, example: "7", schema: {type: string}}
            requestBody:
              $ref: "#/components/requestBodies/Order"
            responses:
              "200": {description: ok}
        /orders:
          get:
            responses:
              "200": {description: ok}
      components:
        parameters:
          Id: {name: id, in: path, required: true, schema: {type: integer, minimum: 5}}
        requestBodies:
          Order:
            content:
              application/json:
                schema: {$ref: "#/components/schemas/Order"}
        schemas:
          Order:
            allOf:
              - type: object
                required: [state, lines, note]
                properties:
                  state: {type: string, enum: [OPEN, CLOSED]}
                  lines: {type: array, minItems: 2, items: {$ref: "#/components/schemas/Line"}}
                  note: {type: string, minLength: 8}
                  ignored: {type: string}
          Line:
            type: object
            required: [code, amount, gift, mail, next]
            properties:
              code: {type: string, maxLength: 3}
              amount: {type: number, exclusiveMinimum: 2}
              gift: {type: boolean}
              mail: {type: string, format: email}
              next: {$ref: "#/components/schemas/Line"}
      """;

  private final ContractOperationTests generator = new ContractOperationTests();

  private final JsonNode tests =
      JsonMapper.builder().build().readTree(generator.tests(CONTRACT).text());

  private JsonNode test(String name) {
    return tests
        .valueStream()
        .filter(test -> name.equals(test.get("name").asString()))
        .findFirst()
        .orElseThrow();
  }

  /** PRD-007 NFR-002. */
  @Test
  void givesTheSameBytesForTheSameContract() {
    assertThat(generator.tests(CONTRACT)).isEqualTo(new ContractOperationTests().tests(CONTRACT));
    assertThat(generator.tests(CONTRACT).text()).doesNotContain("\r");
  }

  /** PRD-007 AC-003. */
  @Test
  void testsEveryOperationInPathOrder() {
    assertThat(tests.valueStream().map(test -> test.get("name").asString()))
        .containsExactly("GET /orders", "PUT /orders/{id}", "DELETE /orders/{id}", "GET /reports");
  }

  @Test
  void asksSuccessOfReadsThatNameNothing() {
    assertThat(test("GET /orders").get("succeeds").asBoolean()).isTrue();
    assertThat(test("GET /reports").get("succeeds").asBoolean()).isFalse();
    assertThat(test("DELETE /orders/{id}").get("succeeds").asBoolean()).isFalse();
  }

  @Test
  void fillsPathsQueriesAndHeadersUnderTheServersPath() {
    assertThat(test("GET /reports").get("uri").asString())
        .isEqualTo("/api/reports?from=2026-01-01");
    assertThat(test("PUT /orders/{id}").get("uri").asString()).isEqualTo("/api/orders/5");
    assertThat(test("PUT /orders/{id}").get("headers").get("If-Match").asString()).isEqualTo("7");
  }

  @Test
  void needsTokensWithTheScopesUnlessTheContractOpensTheOperation() {
    assertThat(test("GET /orders").get("secured").asBoolean()).isTrue();
    assertThat(test("GET /orders").get("scopes").valueStream().map(JsonNode::asString))
        .isEqualTo(List.of("orders:read"));
    assertThat(test("GET /reports").get("secured").asBoolean()).isFalse();
  }

  @Test
  void buildsBodiesWithTheRequiredPropertiesAndStopsAtRecursion() {
    JsonNode body =
        JsonMapper.builder().build().readTree(test("PUT /orders/{id}").get("body").asString());

    assertThat(body.propertyNames()).containsExactly("state", "lines", "note");
    assertThat(body.get("state").asString()).isEqualTo("OPEN");
    assertThat(body.get("note").asString()).isEqualTo("sampleaa");
    assertThat(body.get("lines")).hasSize(2);
    JsonNode line = body.get("lines").get(0);
    assertThat(line.get("code").asString()).isEqualTo("sam");
    assertThat(line.get("amount").asDouble()).isEqualTo(3.0);
    assertThat(line.get("gift").asBoolean()).isTrue();
    assertThat(line.get("mail").asString()).isEqualTo("user@example.com");
    assertThat(line.get("next").get("next").get("code").asString()).isEqualTo("sam");
  }
}
