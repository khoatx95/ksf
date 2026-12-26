package com.kbi.etl.adapter.out.validation;

import com.kbi.etl.application.port.out.RecordChecks;
import com.kbi.etl.domain.model.SourceSchema;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Checks records against JSON Schema 2020-12; references to other documents are not followed. */
public final class JsonSchemaChecks implements RecordChecks {

  private static final String DIALECT = "https://json-schema.org/draft/2020-12/schema";
  private static final int MAX_VIOLATIONS = 10;

  private final JsonMapper json = JsonMapper.builder().build();

  @Override
  public Optional<String> refusal(String schema) {
    JsonNode document = json.readTree(schema);
    if (!document.isObject() || !"object".equals(document.path("type").asString(""))) {
      return Optional.of("A schema is a JSON object that describes records of type object");
    }
    if (!DIALECT.equals(document.path("$schema").asString(DIALECT))) {
      return Optional.of("A schema follows JSON Schema draft 2020-12");
    }
    if (document.findValues("$ref").stream().anyMatch(JsonSchemaChecks::leadsOutside)
        || document.findValues("$dynamicRef").stream().anyMatch(JsonSchemaChecks::leadsOutside)) {
      return Optional.of("A schema refers only to its own definitions");
    }
    Schema rules = registry().getSchema(SchemaLocation.of(DIALECT));
    return rules.validate(document).stream()
        .findFirst()
        .map(error -> "Not a valid schema at " + error.getInstanceLocation())
        .or(() -> unusable(document));
  }

  private static boolean leadsOutside(JsonNode reference) {
    return reference.isString() && !reference.asString().startsWith("#");
  }

  /** The rules of schemas do not cover a pattern or a reference that leads nowhere. */
  private static Optional<String> unusable(JsonNode document) {
    try {
      Schema schema = registry().getSchema(document);
      schema.initializeValidators();
      return Optional.empty();
    } catch (RuntimeException e) {
      LoggerFactory.getLogger(JsonSchemaChecks.class).debug("a schema cannot be used", e);
      return Optional.of("The schema has a pattern or a reference that cannot be used");
    }
  }

  @Override
  public Function<String, List<String>> of(SourceSchema schema) {
    Schema compiled = registry().getSchema(json.readTree(schema.document()));
    return record ->
        compiled.validate(json.readTree(record)).stream()
            .limit(MAX_VIOLATIONS)
            // The message of the library can hold the value, so only the rule and place are kept.
            .map(error -> error.getKeyword() + " at " + error.getInstanceLocation())
            .toList();
  }

  /** One for each schema: a registry remembers what it read under the {@code $id} of a schema. */
  private static SchemaRegistry registry() {
    return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
  }
}
