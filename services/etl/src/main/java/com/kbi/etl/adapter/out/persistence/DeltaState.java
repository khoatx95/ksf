package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.domain.model.TableName;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A Delta table while its log is read: every action changes it (Delta protocol, reader 1). */
final class DeltaState {

  private record Position(long version, long updatedAt) {}

  private final TableName table;
  private final JsonMapper json;
  private final Map<String, DataFile> files = new LinkedHashMap<>();
  private final Map<String, Long> modified = new HashMap<>();
  private final Map<String, Long> removed = new HashMap<>();
  private final Map<String, Position> positions = new HashMap<>();
  private @Nullable JsonNode metadata;
  private long version = -1;
  private long changedAt;

  DeltaState(TableName table, JsonMapper json) {
    this.table = table;
    this.json = json;
  }

  /** Applies the actions of a version, or of a checkpoint of all versions up to it. */
  void apply(long number, Stream<String> actions) {
    version = number;
    actions.filter(line -> !line.isBlank()).map(json::readTree).forEach(this::apply);
  }

  private void apply(JsonNode action) {
    JsonNode add = action.path("add");
    JsonNode remove = action.path("remove");
    JsonNode position = action.path("txn");
    if (add.isObject()) {
      String path = table.folder() + add.required("path").asString();
      files.put(path, file(path, add));
      modified.put(path, add.required("modificationTime").asLong());
      removed.remove(path);
    } else if (remove.isObject()) {
      String path = table.folder() + remove.required("path").asString();
      files.remove(path);
      modified.remove(path);
      removed.put(path, remove.required("deletionTimestamp").asLong());
    } else if (position.isObject()) {
      positions.put(
          position.required("appId").asString(),
          new Position(
              position.required("version").asLong(), position.path("lastUpdated").asLong(0)));
    } else if (action.path("metaData").isObject()) {
      metadata = action.required("metaData");
    } else if (action.path("commitInfo").isObject()) {
      changedAt = action.required("commitInfo").required("timestamp").asLong();
    }
  }

  private DataFile file(String path, JsonNode add) {
    Map<String, String> partition = new HashMap<>();
    add.path("partitionValues")
        .properties()
        .forEach(value -> partition.put(value.getKey(), value.getValue().asString()));
    long records = json.readTree(add.path("stats").asString("{}")).path("numRecords").asLong(0);
    return new DataFile(path, partition, add.required("size").asLong(), records);
  }

  TableSnapshot snapshot() {
    JsonNode about = Objects.requireNonNull(metadata, "The log has no metadata");
    Map<String, String> properties = new HashMap<>();
    about
        .path("configuration")
        .properties()
        .forEach(value -> properties.put(value.getKey(), value.getValue().asString()));
    Map<String, Long> reached = new HashMap<>();
    positions.forEach((input, position) -> reached.put(input, position.version()));
    return new TableSnapshot(
        table,
        version,
        Instant.ofEpochMilli(changedAt),
        DeltaActions.columns(json.readTree(about.required("schemaString").asString())).stream()
            .filter(column -> !table.layer().partitions().contains(column.name()))
            .toList(),
        properties,
        List.copyOf(files.values()),
        reached);
  }

  /** The actions that make this state from nothing, without what nobody asks for after the time. */
  List<String> checkpoint(DeltaActions actions, Instant before) {
    List<String> lines = new ArrayList<>();
    lines.add(actions.protocol());
    lines.add(
        json.writeValueAsString(
            Map.of("metaData", Objects.requireNonNull(metadata, "The log has no metadata"))));
    positions.forEach((input, position) -> {
      if (position.updatedAt() >= before.toEpochMilli()) {
        lines.add(actions.position(input, position.version(), position.updatedAt()));
      }
    });
    files.forEach((path, file) ->
        lines.add(
            actions.add(table, file, Objects.requireNonNullElse(modified.get(path), 0L), false)));
    removed.forEach((path, at) -> {
      if (at >= before.toEpochMilli()) {
        lines.add(actions.remove(table, path, at, false));
      }
    });
    return lines;
  }

  Set<String> paths() {
    return Set.copyOf(files.keySet());
  }
}
