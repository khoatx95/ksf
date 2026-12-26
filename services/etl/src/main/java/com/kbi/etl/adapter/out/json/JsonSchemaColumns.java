package com.kbi.etl.adapter.out.json;

import com.kbi.etl.application.port.out.RecordSchemas;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.LakeColumn;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the columns of records from the properties of their JSON Schema. */
public final class JsonSchemaColumns implements RecordSchemas {

  private final JsonMapper json;

  /** Reads with the mapper of the application. */
  public JsonSchemaColumns(JsonMapper json) {
    this.json = json;
  }

  @Override
  public List<LakeColumn> columns(String schema) {
    return read(json.readTree(schema));
  }

  @Override
  public List<LakeColumn> changedColumns(String schema) {
    return read(json.readTree(schema).at("/properties/after"));
  }

  private static List<LakeColumn> read(JsonNode schema) {
    try {
      return schema.path("properties").properties().stream()
          .map(property -> new LakeColumn(property.getKey(), type(property.getValue())))
          .toList();
    } catch (IllegalArgumentException e) {
      throw new StepFailedException(
          Objects.requireNonNullElse(e.getMessage(), "A column is not valid"), e);
    }
  }

  /** What is no simple value stays JSON in a text. */
  private static ColumnType type(JsonNode property) {
    JsonNode type = property.path("type");
    List<String> types =
        (type.isArray() ? type.valueStream() : Stream.of(type))
            .map(name -> name.asString(""))
            .filter(name -> !name.equals("null"))
            .toList();
    if (types.size() != 1) {
      return ColumnType.STRING;
    }
    return switch (types.getFirst()) {
      case "integer" -> ColumnType.BIGINT;
      case "number" -> ColumnType.DOUBLE;
      case "boolean" -> ColumnType.BOOLEAN;
      case "string" ->
          switch (property.path("format").asString("")) {
            case "date-time" -> ColumnType.TIMESTAMP;
            case "date" -> ColumnType.DATE;
            default -> ColumnType.STRING;
          };
      default -> ColumnType.STRING;
    };
  }
}
