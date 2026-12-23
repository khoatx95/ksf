package com.kbi.factory.adapter.out.validation;

import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.SubmissionError;
import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;
import tools.jackson.dataformat.yaml.YAMLParser;

/**
 * Checks an OpenAPI 3.0 or 3.1 contract in YAML or JSON: its syntax, the official meta-schema of
 * its version, and that every reference points inside the document. No reference is ever fetched.
 */
final class OpenApiContractCheck {

  private static final Pattern VERSION_3_0 = Pattern.compile("3\\.0\\.\\d{1,3}");
  private static final Pattern VERSION_3_1 = Pattern.compile("3\\.1\\.\\d{1,3}");
  private static final String SCHEMA_3_0 = "https://spec.openapis.org/oas/3.0/schema/2024-10-18";
  private static final String SCHEMA_3_1 =
      "https://spec.openapis.org/oas/3.1/schema-base/2026-11-05";

  private final YAMLMapper yaml =
      YAMLMapper.builder()
          .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
          .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .build();
  private final Schema schema30;
  private final Schema schema31;

  OpenApiContractCheck() {
    JsonMapper json = JsonMapper.builder().build();
    Map<String, String> schemas = new HashMap<>();
    for (String file :
        List.of("schema-3.0", "schema-3.1", "schema-base-3.1", "dialect-3.1", "meta-3.1")) {
      String text = ClasspathSchemas.read("openapi/" + file + ".json");
      JsonNode document = json.readTree(text);
      JsonNode id = document.has("$id") ? document.path("$id") : document.path("id");
      schemas.put(id.asString(), text);
    }
    SchemaRegistry registry =
        SchemaRegistry.withDefaultDialect(
            SpecificationVersion.DRAFT_2020_12, builder -> builder.schemas(schemas));
    this.schema30 = registry.getSchema(SchemaLocation.of(SCHEMA_3_0));
    this.schema31 = registry.getSchema(SchemaLocation.of(SCHEMA_3_1));
  }

  List<SubmissionError> check(String contract) {
    JsonNode document;
    try {
      if (hasAlias(contract)) {
        return error("", "YAML aliases are not supported: write each part out, or use $ref");
      }
      document = yaml.readTree(contract);
    } catch (JacksonException e) {
      var location = e.getLocation();
      String at = location == null ? "" : ":" + location.getLineNr() + ":" + location.getColumnNr();
      return List.of(
          new SubmissionError(
              DesignDocument.CONTRACT_PATH + at,
              "Not a single YAML or JSON document: " + firstLine(e.getOriginalMessage())));
    }
    String version = document.path("openapi").asString("");
    Schema schema;
    if (VERSION_3_1.matcher(version).matches()) {
      schema = schema31;
    } else if (VERSION_3_0.matcher(version).matches()) {
      schema = schema30;
    } else {
      return error("/openapi", "The contract must name an OpenAPI 3.0.x or 3.1.x version");
    }
    List<SubmissionError> errors = new ArrayList<>();
    for (Error found : FollowingErrors.without(schema.validate(document))) {
      errors.add(located(found.getInstanceLocation().toString(), found.getMessage()));
    }
    ContractReferences.check(document, errors);
    return errors;
  }

  private boolean hasAlias(String contract) {
    try (JsonParser parser = yaml.createParser(contract)) {
      while (parser.nextToken() != null) {
        if (parser instanceof YAMLParser yamlParser && yamlParser.isCurrentAlias()) {
          return true;
        }
      }
      return false;
    }
  }

  static String escaped(String key) {
    return key.replace("~", "~0").replace("/", "~1");
  }

  static SubmissionError located(String pointer, String message) {
    return new SubmissionError(DesignDocument.CONTRACT_PATH + "#" + pointer, message);
  }

  private static List<SubmissionError> error(String pointer, String message) {
    return List.of(located(pointer, message));
  }

  private static String firstLine(String message) {
    int end = message.indexOf('\n');
    return end < 0 ? message : message.substring(0, end);
  }
}
