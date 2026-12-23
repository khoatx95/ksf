package com.kbi.factory.adapter.out.validation;

import com.kbi.factory.domain.model.SubmissionError;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** Checks that every reference of a contract points to something inside it. */
final class ContractReferences {

  /** Keys under which the names are the author's, so no name there is a keyword. */
  private static final Set<String> NAMED =
      Set.of(
          "properties",
          "patternProperties",
          "$defs",
          "schemas",
          "responses",
          "parameters",
          "examples",
          "requestBodies",
          "headers",
          "securitySchemes",
          "links",
          "callbacks",
          "pathItems",
          "paths",
          "content");

  /** Keys whose value is sample data, in which {@code $ref} is only a name. */
  private static final Set<String> DATA = Set.of("example", "default", "const", "enum", "value");

  private ContractReferences() {}

  static void check(JsonNode document, List<SubmissionError> errors) {
    references(document, document, "", false, errors);
  }

  private static void references(
      JsonNode root, JsonNode node, String path, boolean named, List<SubmissionError> errors) {
    if (node.isArray()) {
      for (int index = 0; index < node.size(); index++) {
        references(root, node.get(index), path + "/" + index, false, errors);
      }
      return;
    }
    for (Map.Entry<String, JsonNode> field : node.properties()) {
      member(root, field, path, named, errors);
    }
  }

  private static void member(
      JsonNode root,
      Map.Entry<String, JsonNode> member,
      String path,
      boolean named,
      List<SubmissionError> errors) {
    String key = member.getKey();
    JsonNode value = member.getValue();
    String at = path + "/" + OpenApiContractCheck.escaped(key);
    boolean keyword = !named;
    if (keyword && "$ref".equals(key) && value.isString()) {
      reference(root, value.asString(), at, errors);
    } else if (named || !holdsData(key)) {
      references(root, value, at, keyword && NAMED.contains(key), errors);
    }
  }

  private static boolean holdsData(String key) {
    return DATA.contains(key) || key.startsWith("x-");
  }

  private static void reference(
      JsonNode root, String target, String at, List<SubmissionError> errors) {
    if (!target.startsWith("#/")) {
      errors.add(
          OpenApiContractCheck.located(
              at, "Only references inside the document, starting with #/, are allowed"));
    } else if (root.at(target.substring(1)).isMissingNode()) {
      errors.add(OpenApiContractCheck.located(at, "Nothing is at " + target));
    }
  }
}
