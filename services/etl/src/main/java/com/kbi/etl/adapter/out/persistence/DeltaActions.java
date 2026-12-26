package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.TableName;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Writes the actions of the Delta protocol, reader version 1 and writer version 2, as JSON. */
final class DeltaActions {

  private static final Map<String, String> TYPES = Map.of("BIGINT", "long", "DECIMAL", "decimal");

  private final JsonMapper json;

  DeltaActions(JsonMapper json) {
    this.json = json;
  }

  String protocol() {
    return line("protocol", Map.of("minReaderVersion", 1, "minWriterVersion", 2));
  }

  String info(String operation, long at) {
    return line(
        "commitInfo",
        Map.of(
            "timestamp",
            at,
            "operation",
            operation,
            "operationParameters",
            Map.of(),
            "engineInfo",
            "kbi-etl"));
  }

  String metadata(TableName table, List<LakeColumn> columns, Map<String, String> properties) {
    List<LakeColumn> all = new ArrayList<>(columns);
    table.layer().partitions().forEach(name -> all.add(new LakeColumn(name, ColumnType.STRING)));
    List<Map<String, Object>> fields = new ArrayList<>();
    for (LakeColumn column : all) {
      fields.add(
          Map.of(
              "name",
              column.name(),
              "type",
              type(column.type()),
              "nullable",
              true,
              "metadata",
              Map.of()));
    }
    return line(
        "metaData",
        Map.of(
            // The same for all versions of a table, as readers require.
            "id",
            UUID.nameUUIDFromBytes(table.folder().getBytes(StandardCharsets.UTF_8)).toString(),
            "format",
            Map.of("provider", "parquet", "options", Map.of()),
            "schemaString",
            json.writeValueAsString(Map.of("type", "struct", "fields", fields)),
            "partitionColumns",
            table.layer().partitions(),
            "configuration",
            properties));
  }

  private static String type(ColumnType type) {
    String name = type.name();
    int digits = name.indexOf('(');
    return digits < 0
        ? TYPES.getOrDefault(name, name.toLowerCase(Locale.ROOT))
        : "decimal" + name.substring(digits);
  }

  /** The columns of a schema that this class wrote. */
  static List<LakeColumn> columns(JsonNode schema) {
    return schema
        .required("fields")
        .valueStream()
        .map(field -> {
          String type = field.required("type").asString().toUpperCase(Locale.ROOT);
          return new LakeColumn(
              field.required("name").asString(),
              new ColumnType(type.equals("LONG") ? "BIGINT" : type));
        })
        .toList();
  }

  String position(String input, long version, long at) {
    return line("txn", Map.of("appId", input, "version", version, "lastUpdated", at));
  }

  String add(TableName table, DataFile file, long at, boolean isChange) {
    return line(
        "add",
        Map.of(
            "path",
            file.path().substring(table.folder().length()),
            "partitionValues",
            file.partition(),
            "size",
            file.bytes(),
            "modificationTime",
            at,
            "dataChange",
            isChange,
            "stats",
            "{\"numRecords\":" + file.records() + "}"));
  }

  /** A file with rows that another one had; the tag tells who reads only new files. */
  String substitute(TableName table, DataFile file, String replaced, long at) {
    return line(
        "add",
        Map.of(
            "path",
            file.path().substring(table.folder().length()),
            "partitionValues",
            file.partition(),
            "size",
            file.bytes(),
            "modificationTime",
            at,
            "dataChange",
            false,
            "stats",
            "{\"numRecords\":" + file.records() + "}",
            "tags",
            Map.of(DeltaLog.REPLACES, replaced.substring(table.folder().length()))));
  }

  String remove(TableName table, String path, long at, boolean isChange) {
    return line(
        "remove",
        Map.of(
            "path",
            path.substring(table.folder().length()),
            "deletionTimestamp",
            at,
            "dataChange",
            isChange));
  }

  private String line(String action, Map<String, ?> content) {
    return json.writeValueAsString(Map.of(action, content));
  }
}
