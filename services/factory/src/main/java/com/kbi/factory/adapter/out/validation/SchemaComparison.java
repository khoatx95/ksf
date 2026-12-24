package com.kbi.factory.adapter.out.validation;

import com.kbi.factory.domain.model.BreakingChange;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * Breaking changes between two schemas, which depend on who sends the value. In a request the
 * service receives it: it breaks when fewer types or values are accepted, a property became
 * required or a property is refused. In a response the client receives it: it breaks when more
 * types or values may come, or a property disappears or is no longer always there. A changed {@code
 * oneOf}, {@code anyOf} or {@code not} is reported as such.
 */
final class SchemaComparison {

  private static final int MAX_DEPTH = 32;

  private final JsonNode before;
  private final JsonNode after;
  private final List<BreakingChange> found;
  private final Set<String> seen = new HashSet<>();

  SchemaComparison(JsonNode before, JsonNode after, List<BreakingChange> found) {
    this.before = before;
    this.after = after;
    this.found = found;
  }

  void request(JsonNode earlier, JsonNode later, String where) {
    compare(earlier, later, true, where, 0);
  }

  void response(JsonNode earlier, JsonNode later, String where) {
    compare(earlier, later, false, where, 0);
  }

  private void compare(JsonNode earlier, JsonNode later, boolean request, String where, int depth) {
    // A pair of referenced schemas is compared once, which also ends recursive schemas.
    String pair =
        request + " " + earlier.path("$ref").asString("") + " " + later.path("$ref").asString("");
    if ((earlier.has("$ref") && later.has("$ref") && !seen.add(pair)) || depth > MAX_DEPTH) {
      return;
    }
    Shape old = Shape.of(before, earlier);
    Shape now = Shape.of(after, later);
    values(old.types(), now.types(), request, "type", where);
    values(old.values(), now.values(), request, "value", where);
    if (!old.composition().equals(now.composition())) {
      report(where, "The alternatives of the schema (oneOf, anyOf, not) changed");
    }
    properties(old, now, request, where, depth);
    if (!old.items().isMissingNode() && !now.items().isMissingNode()) {
      compare(old.items(), now.items(), request, where + "[]", depth + 1);
    }
  }

  private void properties(Shape old, Shape now, boolean request, String where, int depth) {
    old.properties()
        .forEach((name, schema) -> {
          JsonNode kept = now.properties().get(name);
          String at = where + "." + name;
          if (kept == null) {
            if (!request) {
              report(at, "The property was removed");
            } else if (now.closed()) {
              report(at, "The property is no longer accepted");
            }
            return;
          }
          if (!request && old.required().contains(name) && !now.required().contains(name)) {
            report(at, "The property is no longer always present");
          }
          compare(schema, kept, request, at, depth + 1);
        });
    if (request) {
      now.required().stream()
          .filter(name -> !old.required().contains(name))
          .forEach(name -> report(where + "." + name, "The property became required"));
    }
  }

  /** The allowed set of types or values; an empty set means no restriction. */
  private void values(
      Set<String> earlier, Set<String> later, boolean request, String what, String where) {
    Set<String> from = request ? earlier : later;
    Set<String> to = request ? later : earlier;
    if (to.isEmpty()) {
      return;
    }
    if (from.isEmpty()) {
      report(where, "The " + what + " is " + (request ? "now restricted" : "no longer restricted"));
      return;
    }
    from.stream()
        .filter(entry -> !to.contains(entry))
        .forEach(entry ->
            report(
                where,
                "The " + what + " " + entry + (request ? " is no longer accepted" : " is new")));
  }

  private void report(String where, String description) {
    found.add(new BreakingChange(where, description));
  }

  /** What a schema says, with its references followed and its {@code allOf} parts merged. */
  private record Shape(
      Set<String> types,
      Set<String> values,
      Map<String, JsonNode> properties,
      Set<String> required,
      boolean closed,
      JsonNode items,
      List<String> composition) {

    static Shape of(JsonNode document, JsonNode schema) {
      Set<String> types = new LinkedHashSet<>();
      Set<String> values = new LinkedHashSet<>();
      Map<String, JsonNode> properties = new LinkedHashMap<>();
      Set<String> required = new LinkedHashSet<>();
      List<JsonNode> parts = new java.util.ArrayList<>();
      parts(document, schema, parts, 0);
      boolean closed = false;
      JsonNode items = tools.jackson.databind.node.MissingNode.getInstance();
      List<String> composition = new java.util.ArrayList<>();
      for (JsonNode part : parts) {
        JsonNode type = part.path("type");
        if (type.isString()) {
          types.add(type.asString());
        } else {
          type.forEach(entry -> types.add(entry.asString()));
        }
        if (part.path("nullable").asBoolean(false)) {
          types.add("null");
        }
        part.path("enum").forEach(entry -> values.add(entry.toString()));
        if (part.has("const")) {
          values.add(part.path("const").toString());
        }
        part.path("properties")
            .properties()
            .forEach(entry -> properties.put(entry.getKey(), entry.getValue()));
        part.path("required").forEach(entry -> required.add(entry.asString()));
        closed |=
            part.path("additionalProperties").isBoolean()
                && !part.path("additionalProperties").asBoolean();
        if (part.has("items")) {
          items = part.path("items");
        }
        alternatives(part, composition);
      }
      return new Shape(types, values, properties, required, closed, items, composition);
    }

    private static void alternatives(JsonNode part, List<String> composition) {
      for (String keyword : List.of("oneOf", "anyOf", "not")) {
        if (part.has(keyword)) {
          composition.add(keyword + " " + part.path(keyword));
        }
      }
    }

    private static void parts(JsonNode document, JsonNode schema, List<JsonNode> parts, int depth) {
      JsonNode resolved = References.resolve(document, schema);
      parts.add(resolved);
      if (depth < MAX_DEPTH) {
        resolved.path("allOf").forEach(part -> parts(document, part, parts, depth + 1));
      }
    }
  }
}
