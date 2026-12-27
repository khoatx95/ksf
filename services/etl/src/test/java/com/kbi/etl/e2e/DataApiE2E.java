package com.kbi.etl.e2e;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import io.restassured.http.ContentType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The published data that applications and partners read from the deployed containers (PRD-024).
 */
class DataApiE2E {

  private static final String DATASETS = Stack.setting("DATA_API_URL") + "/v1/datasets";

  @BeforeAll
  static void publish() {
    // Neither the lake nor the warehouse has a table before.
    LakehouseE2E.make("orders", "order-totals");
    WarehouseE2E.build();
  }

  @Test
  @DisplayName("AC-001: the partner reads its dataset and cannot tell that another one exists")
  void readsAsPartner() {
    String partner = Stack.token("PARTNER");

    Stack.as(partner)
        .get(DATASETS)
        .then()
        .statusCode(200)
        .body("items.name", contains("orders-by-day"))
        .body("items[0].refreshedAt", notNullValue());
    Stack.as(partner)
        .get(DATASETS + "/orders-by-day/records")
        .then()
        .statusCode(200)
        .body("refreshedAt", notNullValue());
    for (String other : List.of("order-deliveries", "no-such-one")) {
      Stack.as(partner)
          .get(DATASETS + "/" + other + "/records")
          .then()
          .statusCode(404)
          .body("detail", equalTo("Dataset not found"));
    }
    Stack.as(partner).get(Stack.setting("BASE_URL") + "/v1/sources").then().statusCode(403);
  }

  @Test
  @DisplayName("AC-004: an application reads all datasets, but not the restricted field")
  void readsAsApplication() {
    String application = Stack.token("APPLICATION");
    String graph = Stack.setting("DATA_API_URL") + "/v1/graphql";

    Stack.as(application)
        .contentType(ContentType.JSON)
        .body(
            Map.of(
                "query",
                "{customerChanges{refreshedAt items{customerId}} orderTotals{refreshedAt}"
                    + " orderDeliveries{refreshedAt} ordersByDay{refreshedAt}}"))
        .post(graph)
        .then()
        .statusCode(200)
        .body("errors", nullValue())
        .body("data.customerChanges.refreshedAt", notNullValue());
    Stack.as(application)
        .contentType(ContentType.JSON)
        .body(Map.of("query", "{customerChanges{items{customerName}}}"))
        .post(graph)
        .then()
        .statusCode(200)
        .body("errors[0].extensions.classification", equalTo("ValidationError"));
  }
}
