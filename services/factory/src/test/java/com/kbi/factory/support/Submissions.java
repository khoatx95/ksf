package com.kbi.factory.support;

import com.kbi.factory.domain.model.MigrationFile;
import java.util.List;
import java.util.Map;

/** A spec and a design that pass every check, for tests to change. */
public final class Submissions {

  /** One question of it is answered, one is not. */
  public static final String UNANSWERED = "Which currency do orders use?";

  public static final String CONTRACT =
      """
      openapi: 3.1.0
      info:
        title: orders
        version: "1"
      paths:
        /v1/orders/{id}:
          get:
            operationId: getOrder
            parameters:
              - name: id
                in: path
                required: true
                schema: {type: string, format: uuid}
            responses:
              "200":
                description: The order.
                content:
                  application/json:
                    schema: {$ref: "#/components/schemas/Order"}
      components:
        schemas:
          Order:
            type: object
            required: [id]
            properties:
              id: {type: string, format: uuid}
      """;

  public static final String MIGRATION =
      """
      -- Orders (BR-001).
      create table customer_order (
          id uuid not null,
          quantity integer not null,
          placed_at timestamptz not null default now(),
          constraint pk_customer_order primary key (id),
          constraint ck_customer_order_quantity check (quantity > 0)
      );
      comment on table customer_order is 'One order; a semicolon here ; ends nothing.';
      create index ix_customer_order_placed on customer_order (placed_at) where quantity > 1;
      """;

  private Submissions() {}

  /** A spec with one entity, rule, use case and assumption, and two open questions. */
  public static Map<String, Object> spec() {
    return Map.of(
        "entities",
        List.of(Map.of("name", "Order", "description", "What a customer buys.")),
        "rules",
        List.of(Map.of("id", "BR-001", "statement", "A quantity is positive.")),
        "useCases",
        List.of(Map.of("name", "Read an order", "description", "A customer reads it.")),
        "assumptions",
        List.of("One shop."),
        "openQuestions",
        List.of(
            Map.of("question", UNANSWERED, "answer", ""),
            Map.of("question", "Who may cancel?", "answer", "The customer.")));
  }

  /** One migration, of the table that the contract reads. */
  public static List<MigrationFile> migrations() {
    return List.of(new MigrationFile("V1__create_order.sql", MIGRATION));
  }
}
