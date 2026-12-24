package com.kbi.factory.adapter.out.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.domain.model.BreakingChange;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What counts as breaking between two contracts (PRD-006 FR-002). */
class OpenApiContractComparerTest {

  private static final String BASE =
      """
      openapi: 3.1.0
      paths:
        /v1/orders/{id}:
          parameters:
            - {name: id, in: path, required: true, schema: {type: string}}
          post:
            parameters:
              - {name: mode, in: query, schema: {type: string, enum: [fast, slow]}}
            requestBody:
              content:
                application/json:
                  schema: {$ref: "#/components/schemas/Order"}
            responses:
              "200":
                content:
                  application/json:
                    schema: {$ref: "#/components/schemas/Order"}
      components:
        schemas:
          Order:
            type: object
            required: [id]
            properties:
              id: {type: string}
              note: {type: string}
              state: {type: string, enum: [OPEN, DONE]}
              lines: {type: array, items: {type: integer}}
              parent: {$ref: "#/components/schemas/Order"}
      """;

  private final OpenApiContractComparer comparer = new OpenApiContractComparer();

  private List<BreakingChange> changes(String from, String to) {
    assertThat(BASE).contains(from);
    return comparer.breakingChanges(BASE, BASE.replace(from, to));
  }

  @Test
  void findsNothingInTheSameContract() {
    assertThat(comparer.breakingChanges(BASE, BASE)).isEmpty();
  }

  @Test
  void ignoresNamesOfPathParameters() {
    String renamed = BASE.replace("{id}", "{orderId}").replace("name: id", "name: orderId");

    assertThat(comparer.breakingChanges(BASE, renamed)).isEmpty();
  }

  /** PRD-006 AC-002. */
  @ParameterizedTest(name = "{2}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          post:                              | get:                                  | The operation was removed
          {name: mode, in: query,            | {name: mode, required: true, in: query, | The parameter became required
          enum: [fast, slow]                 | enum: [fast]                          | value "slow" is no longer accepted
          required: [id]                     | required: [id, note]                  | The property became required
          required: [id]                     | required: []                          | no longer always present
          note: {type: string}               | other: {type: string}                 | The property was removed
          note: {type: string}               | note: {type: integer}                 | type string is no longer accepted
          enum: [OPEN, DONE]                 | enum: [OPEN, DONE, LOST]              | value "LOST" is new
          items: {type: integer}             | items: {type: string}                 | type integer is no longer accepted
          note: {type: string}               | note: {type: string, enum: [a]}       | The value is now restricted
          state: {type: string, enum: [OPEN, DONE]} | state: {type: string}          | The value is no longer restricted
          note: {type: string}               | note: {oneOf: [{type: string}]}       | alternatives of the schema
          "200":                             | "201":                                | The response was removed
          """)
  void reports(String from, String to, String description) {
    assertThat(changes(from, to)).anyMatch(change -> change.description().contains(description));
  }

  @Test
  void reportsPropertiesRefusedByNowClosedRequests() {
    String open = "        note: {type: string}\n";
    String closed = BASE.replace("      required: [id]\n", "      additionalProperties: false\n");

    assertThat(comparer.breakingChanges(BASE, closed.replace(open, "")))
        .anyMatch(change -> change.description().equals("The property is no longer accepted"));
  }

  @Test
  void reportsRemovedMediaTypes() {
    String after = BASE.replace("application/json", "application/xml");

    assertThat(comparer.breakingChanges(BASE, after))
        .extracting(BreakingChange::description)
        .contains(
            "application/json is no longer accepted", "application/json is no longer returned");
  }

  @Test
  void reportsNewRequirementsOfRequests() {
    String parameter =
        "        - {name: shop, in: header, required: true, schema: {type: string}}\n";
    String after =
        BASE.replace("      requestBody:\n", "      requestBody:\n        required: true\n")
            .replace("        - {name: mode", parameter + "        - {name: mode");

    assertThat(comparer.breakingChanges(BASE, after))
        .extracting(BreakingChange::description)
        .contains("A request body became required", "A required parameter was added");
  }
}
