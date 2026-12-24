package com.kbi.factory.adapter.out.scaffold;

import java.util.List;
import java.util.stream.StreamSupport;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A value that fits a schema of a contract: the example the contract gives, else the plainest value
 * of the type. An object gets its required properties only.
 */
final class ContractSamples {

  /** A schema that needs itself deeper than this gets null. */
  private static final int MAX_DEPTH = 8;

  /** More elements than a sample needs, whatever the schema asks for. */
  private static final int MAX_ELEMENTS = 100;

  /** Where the schema names a value itself, in the order of preference. */
  private static final List<String> GIVEN = List.of("example", "const", "default");

  private final JsonMapper json;
  private final JsonNode contract;

  ContractSamples(JsonMapper json, JsonNode contract) {
    this.json = json;
    this.contract = contract;
  }

  /** The node, or what its local reference names. */
  JsonNode resolve(JsonNode node) {
    JsonNode target = node;
    for (int hops = 0; hops < MAX_DEPTH && target.has("$ref"); hops++) {
      String reference = target.get("$ref").asString("");
      target = reference.startsWith("#/") ? contract.at(reference.substring(1)) : json.nullNode();
    }
    return target;
  }

  JsonNode sample(JsonNode schema) {
    return sample(schema, 0);
  }

  private JsonNode sample(JsonNode schema, int depth) {
    if (depth > MAX_DEPTH) {
      return json.nullNode();
    }
    JsonNode resolved = resolve(schema);
    for (String keyword : GIVEN) {
      if (resolved.has(keyword)) {
        return resolved.get(keyword);
      }
    }
    for (String keyword : List.of("enum", "examples", "oneOf", "anyOf")) {
      JsonNode choices = resolved.path(keyword);
      if (choices.isArray() && !choices.isEmpty()) {
        JsonNode first = choices.get(0);
        return keyword.endsWith("Of") ? sample(first, depth + 1) : first;
      }
    }
    return resolved.has("allOf") ? combined(resolved, depth) : typed(resolved, depth);
  }

  private JsonNode combined(JsonNode schema, int depth) {
    ObjectNode combined = json.createObjectNode();
    for (JsonNode part : schema.path("allOf")) {
      if (sample(part, depth + 1) instanceof ObjectNode properties) {
        combined.setAll(properties);
      }
    }
    return combined;
  }

  private JsonNode typed(JsonNode schema, int depth) {
    return switch (type(schema)) {
      case "object" -> object(schema, depth);
      case "array" -> array(schema, depth);
      case "integer" -> json.getNodeFactory().numberNode(number(schema).longValue());
      case "number" -> json.getNodeFactory().numberNode(number(schema));
      case "boolean" -> json.getNodeFactory().booleanNode(true);
      case "null" -> json.nullNode();
      default -> json.getNodeFactory().stringNode(text(schema));
    };
  }

  /** The type of the schema; a list of types of OpenAPI 3.1 gives its first that is not null. */
  private static String type(JsonNode schema) {
    JsonNode type = schema.path("type");
    if (type.isArray()) {
      return StreamSupport.stream(type.spliterator(), false)
          .map(name -> name.asString(""))
          .filter(name -> !"null".equals(name))
          .findFirst()
          .orElse("null");
    }
    return type.asString(schema.has("properties") ? "object" : "string");
  }

  private ObjectNode object(JsonNode schema, int depth) {
    ObjectNode object = json.createObjectNode();
    for (JsonNode name : schema.path("required")) {
      String property = name.asString("");
      object.set(property, sample(schema.path("properties").path(property), depth + 1));
    }
    return object;
  }

  private ArrayNode array(JsonNode schema, int depth) {
    ArrayNode array = json.createArrayNode();
    int size = Math.min(schema.path("minItems").asInt(1), MAX_ELEMENTS);
    for (int element = 0; element < size; element++) {
      array.add(sample(schema.path("items"), depth + 1));
    }
    return array;
  }

  private static Double number(JsonNode schema) {
    if (schema.has("minimum")) {
      return schema.get("minimum").asDouble();
    }
    JsonNode above = schema.path("exclusiveMinimum");
    if (above.isNumber()) {
      return above.asDouble() + 1;
    }
    return Math.min(1, schema.path("maximum").asDouble(1));
  }

  private static String text(JsonNode schema) {
    String value =
        switch (schema.path("format").asString("")) {
          case "uuid" -> "00000000-0000-4000-8000-000000000001";
          case "date" -> "2026-01-01";
          case "date-time" -> "2026-01-01T00:00:00Z";
          case "email" -> "user@example.com";
          case "uri" -> "https://example.com/";
          case "byte" -> "c2FtcGxl";
          default -> "sample";
        };
    int shortest = Math.min(schema.path("minLength").asInt(0), MAX_ELEMENTS * MAX_ELEMENTS);
    int longest = schema.path("maxLength").asInt(Integer.MAX_VALUE);
    String padded = value + "a".repeat(Math.max(0, shortest - value.length()));
    return padded.substring(0, Math.max(0, Math.min(padded.length(), longest)));
  }
}
