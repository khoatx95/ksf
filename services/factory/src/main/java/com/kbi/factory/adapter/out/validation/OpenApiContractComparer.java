package com.kbi.factory.adapter.out.validation;

import com.kbi.factory.application.port.out.ContractComparer;
import com.kbi.factory.domain.model.BreakingChange;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * What a client of an earlier contract can no longer rely on (PRD-006 FR-002). Reported are: a
 * removed operation; a new or newly required parameter or request body; a removed request media
 * type, response status or response media type; and in schemas the changes listed at {@link
 * SchemaComparison}. Other changes, such as a narrower length limit, are not reported: the reviewer
 * sees the whole difference as well.
 */
public final class OpenApiContractComparer implements ContractComparer {

  /** Enough to judge a design; a contract that breaks more is rewritten. */
  private static final int MOST = 200;

  private static final List<String> METHODS =
      List.of("get", "put", "post", "delete", "options", "head", "patch", "trace");
  private static final Pattern PATH_PARAMETER = Pattern.compile("\\{[^/}]*}");

  private final YAMLMapper yaml = YAMLMapper.builder().build();

  @Override
  public List<BreakingChange> breakingChanges(String earlier, String later) {
    JsonNode before = yaml.readTree(earlier);
    JsonNode after = yaml.readTree(later);
    List<BreakingChange> found = new ArrayList<>();
    Map<String, Operation> remaining = operations(after);
    operations(before)
        .forEach((key, old) -> {
          Operation now = remaining.get(key);
          if (now == null) {
            found.add(new BreakingChange(old.name(), "The operation was removed"));
          } else {
            compare(before, old, after, now, found);
          }
        });
    return found.size() <= MOST ? found : found.subList(0, MOST);
  }

  /** The operations by method and path, where the names of path parameters do not matter. */
  private static Map<String, Operation> operations(JsonNode document) {
    Map<String, Operation> operations = new LinkedHashMap<>();
    document
        .path("paths")
        .properties()
        .forEach(path -> {
          JsonNode item = References.resolve(document, path.getValue());
          for (String method : METHODS) {
            if (item.has(method)) {
              String name = method.toUpperCase(java.util.Locale.ROOT) + " " + path.getKey();
              operations.put(
                  method + " " + PATH_PARAMETER.matcher(path.getKey()).replaceAll("{}"),
                  new Operation(name, item, item.path(method)));
            }
          }
        });
    return operations;
  }

  private static void compare(
      JsonNode before, Operation old, JsonNode after, Operation now, List<BreakingChange> found) {
    SchemaComparison schemas = new SchemaComparison(before, after, found);
    parameters(before, old, after, now, schemas, found);
    requestBody(before, old, after, now, schemas, found);
    responses(before, old, after, now, schemas, found);
  }

  private static void parameters(
      JsonNode before,
      Operation old,
      JsonNode after,
      Operation now,
      SchemaComparison schemas,
      List<BreakingChange> found) {
    Map<String, JsonNode> earlier = parameters(before, old);
    parameters(after, now)
        .forEach((key, parameter) -> {
          String where = now.name() + " " + key;
          JsonNode previous = earlier.get(key);
          boolean required = parameter.path("required").asBoolean(false);
          if (previous == null) {
            // A path parameter comes with its path, so it is not new to a client of the path.
            if (required && !key.startsWith("path ")) {
              found.add(new BreakingChange(where, "A required parameter was added"));
            }
            return;
          }
          if (required && !previous.path("required").asBoolean(false)) {
            found.add(new BreakingChange(where, "The parameter became required"));
          }
          schemas.request(previous.path("schema"), parameter.path("schema"), where);
        });
  }

  private static Map<String, JsonNode> parameters(JsonNode document, Operation operation) {
    Map<String, JsonNode> parameters = new LinkedHashMap<>();
    for (JsonNode list :
        List.of(operation.path().path("parameters"), operation.body().path("parameters"))) {
      for (JsonNode entry : list) {
        JsonNode parameter = References.resolve(document, entry);
        parameters.put(
            parameter.path("in").asString("") + " " + parameter.path("name").asString(""),
            parameter);
      }
    }
    return parameters;
  }

  private static void requestBody(
      JsonNode before,
      Operation old,
      JsonNode after,
      Operation now,
      SchemaComparison schemas,
      List<BreakingChange> found) {
    JsonNode previous = References.resolve(before, old.body().path("requestBody"));
    JsonNode current = References.resolve(after, now.body().path("requestBody"));
    String where = now.name() + " request body";
    if (current.path("required").asBoolean(false) && !previous.path("required").asBoolean(false)) {
      found.add(new BreakingChange(where, "A request body became required"));
    }
    previous
        .path("content")
        .properties()
        .forEach(media -> {
          JsonNode kept = current.path("content").path(media.getKey());
          if (kept.isMissingNode()) {
            found.add(new BreakingChange(where, media.getKey() + " is no longer accepted"));
          } else {
            schemas.request(media.getValue().path("schema"), kept.path("schema"), where);
          }
        });
  }

  private static void responses(
      JsonNode before,
      Operation old,
      JsonNode after,
      Operation now,
      SchemaComparison schemas,
      List<BreakingChange> found) {
    old.body()
        .path("responses")
        .properties()
        .forEach(response -> {
          String where = now.name() + " response " + response.getKey();
          JsonNode kept = now.body().path("responses").path(response.getKey());
          if (kept.isMissingNode()) {
            found.add(new BreakingChange(where, "The response was removed"));
            return;
          }
          JsonNode current = References.resolve(after, kept);
          References.resolve(before, response.getValue())
              .path("content")
              .properties()
              .forEach(media -> {
                JsonNode same = current.path("content").path(media.getKey());
                if (same.isMissingNode()) {
                  found.add(new BreakingChange(where, media.getKey() + " is no longer returned"));
                } else {
                  schemas.response(media.getValue().path("schema"), same.path("schema"), where);
                }
              });
        });
  }

  /** One operation with the path item that holds it. */
  private record Operation(String name, JsonNode path, JsonNode body) {}
}
