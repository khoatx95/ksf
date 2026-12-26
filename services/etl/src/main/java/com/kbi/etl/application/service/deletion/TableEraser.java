package com.kbi.etl.application.service.deletion;

import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.command.EngineJob.Query;
import com.kbi.etl.application.model.command.EngineJob.Table;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.StoredObject;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.TableName;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Takes rows out of all versions of a table. */
final class TableEraser {

  private static final String ROWS = "rows";
  private static final String FOUND = "found";

  /** So much is copied to the disk of the service at a time. */
  private static final long BATCH_BYTES = 256L * 1024 * 1024;

  /** Received records come all the time, so somebody else may be first with a version. */
  private static final int MAX_ATTEMPTS = 20;

  private final LakehousePorts ports;
  private final TransformEngine engine;

  TableEraser(LakehousePorts ports, TransformEngine engine) {
    this.ports = ports;
    this.engine = engine;
  }

  /**
   * Finds a person in received records. One that does not tell whom it is about, because it broke
   * the contract, is the person's if it has the identifier anywhere.
   */
  String inReceived(String column, String identifier) {
    String anywhere = "instr(payload, '" + identifier + "') > 0";
    return "case when violation is null then coalesce("
        + engine.field("coalesce(document, payload)", column)
        + " = '"
        + identifier
        + "', "
        + anywhere
        + ") else "
        + anywhere
        + " end";
  }

  /** Finds a person in rows with types. */
  String inTyped(String column, String identifier) {
    return "coalesce(cast("
        + engine.quoted(column)
        + " as "
        + engine.type(ColumnType.STRING)
        + ") = '"
        + identifier
        + "', false)";
  }

  /** How many rows of any version match; takes them out if asked to. */
  long erase(TableName table, String match, boolean isDeleting) {
    TableSnapshot current = ports.tables().find(table).orElse(null);
    if (current == null) {
      return 0;
    }
    Map<String, Long> found = new HashMap<>();
    for (List<String> batch : batches(ports.lake().objects(table.folder()))) {
      for (List<String> file :
          ask(
              current,
              batch,
              "select _file, count(*) from rows where " + match + " group by _file")) {
        found.put(file.getFirst(), Long.valueOf(file.getLast()));
      }
    }
    if (isDeleting && !found.isEmpty()) {
      replace(table, match, found.keySet());
      // Older versions cannot be restored without these, which is what the person asked for.
      found.keySet().forEach(ports.lake()::delete);
    }
    return found.values().stream().mapToLong(Long::longValue).sum();
  }

  private static List<List<String>> batches(List<StoredObject> objects) {
    List<List<String>> batches = new ArrayList<>();
    long bytes = BATCH_BYTES;
    for (StoredObject object : objects) {
      if (!object.key().endsWith(".parquet") || object.key().contains("/_delta_log/")) {
        continue;
      }
      if (bytes >= BATCH_BYTES) {
        batches.add(new ArrayList<>());
        bytes = 0;
      }
      batches.getLast().add(object.key());
      bytes += object.bytes();
    }
    return batches;
  }

  private List<List<String>> ask(TableSnapshot table, List<String> files, String sql) {
    return Objects.requireNonNull(
        engine
            .run(
                EngineJob.question(
                    List.of(new Table(ROWS, table.columns(), files)),
                    List.of(new Query(FOUND, sql))))
            .lists()
            .get(FOUND));
  }

  private void replace(TableName table, String match, Set<String> found) {
    Map<String, List<DataFile>> written = new HashMap<>();
    change(
        table,
        current -> {
          Map<DataFile, List<DataFile>> files = new HashMap<>();
          for (DataFile file : current.files()) {
            if (found.contains(file.path())) {
              files.put(
                  file, written.computeIfAbsent(file.path(), path -> rest(current, file, match)));
            }
          }
          return files;
        });
  }

  private List<DataFile> rest(TableSnapshot table, DataFile file, String match) {
    String columns =
        table.columns().stream()
            .map(column -> engine.quoted(column.name()))
            .collect(Collectors.joining(", "));
    String folder = file.path().substring(0, file.path().lastIndexOf('/') + 1) + UUID.randomUUID();
    return engine
        .run(
            new EngineJob(
                List.of(new Table(ROWS, table.columns(), List.of(file.path()))),
                List.of(),
                List.of(),
                "select " + columns + " from rows where not (" + match + ")",
                folder))
        .files()
        .stream()
        .map(rest -> new DataFile(rest.path(), file.partition(), rest.bytes(), rest.records()))
        .toList();
  }

  /** Takes the files out of the table and deletes them. */
  void remove(TableName table, List<DataFile> files) {
    Set<DataFile> gone = Set.copyOf(files);
    change(
        table,
        current ->
            current.files().stream()
                .filter(gone::contains)
                .collect(Collectors.toMap(file -> file, file -> List.of())));
    files.forEach(file -> ports.lake().delete(file.path()));
  }

  private void change(
      TableName table, Function<TableSnapshot, Map<DataFile, List<DataFile>>> change) {
    for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
      TableSnapshot current = ports.tables().find(table).orElseThrow();
      Map<DataFile, List<DataFile>> files = change.apply(current);
      if (files.isEmpty() || ports.tables().replace(current, files)) {
        return;
      }
    }
    throw new StepFailedException("The table " + table.name() + " changes all the time", null);
  }
}
