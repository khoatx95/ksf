package com.kbi.etl.application.service.lakehouse;

import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.command.EngineJob.Query;
import com.kbi.etl.application.model.command.EngineJob.Table;
import com.kbi.etl.application.model.command.TableChange;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.EngineResult;
import com.kbi.etl.application.model.result.TableInput;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.LakeDataset;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Brings what a dataset received into its table with one typed row for each key (PRD-021 FR-003).
 * The table notes up to which version it has read, in the same version as the rows, so a repeated
 * run finds nothing to do (FR-005).
 */
final class SilverMerge {

  private static final Logger LOG = LoggerFactory.getLogger(SilverMerge.class);

  /** Files below this size are put together once there are many. */
  private static final long SMALL_BYTES = 8L * 1024 * 1024;

  private static final int MAX_SMALL_FILES = 20;
  private static final String BRONZE = "bronze";
  private static final String SILVER = "silver";

  private final LakehousePorts ports;

  SilverMerge(LakehousePorts ports) {
    this.ports = ports;
  }

  /** Merges what is new, or once more what was received in the range. */
  void merge(LakeDataset dataset, TransformEngine engine, @Nullable DateRange range) {
    Optional<TableSnapshot> received = ports.tables().find(dataset.bronze());
    if (received.isEmpty()) {
      return;
    }
    TableSnapshot bronze = received.get();
    TableSnapshot silver = ports.tables().find(dataset.silver()).orElse(null);
    List<DataFile> files =
        range == null
            ? unread(bronze, silver)
            : bronze.files().stream().filter(file -> isWithin(file, range)).toList();
    if (files.isEmpty()) {
      return;
    }
    List<LakeColumn> incoming = InputColumns.all(bronze.properties());
    require(dataset, incoming);
    List<LakeColumn> before = silver == null ? List.of() : silver.columns();
    List<LakeColumn> columns = columns(before, incoming);
    MergeSql sql = new MergeSql(engine, dataset, incoming);
    EngineResult result =
        engine.run(
            new EngineJob(
                List.of(
                    new Table(BRONZE, ports.files().columns(), paths(files)),
                    new Table(
                        SILVER,
                        before.isEmpty() ? columns : before,
                        silver == null ? List.of() : paths(silver.files()))),
                List.of(
                    new TypedSql(engine, dataset, incoming).typed(),
                    sql.latest(),
                    sql.changes(),
                    sql.touched(rewritten(silver, columns))),
                List.of(new Query("touched", "select _path from touched"), MergeSql.counts()),
                sql.output(
                    columns,
                    (before.isEmpty() ? columns : before)
                        .stream().map(LakeColumn::name).collect(Collectors.toSet())),
                dataset.silver().folder() + UUID.randomUUID()));
    commit(dataset, silver, result, columns, range == null ? positions(bronze, silver) : Map.of());
  }

  /** How far the table has read, and what that came from (PRD-023 FR-005). */
  private static Map<String, Long> positions(TableSnapshot bronze, @Nullable TableSnapshot silver) {
    Map<String, Long> positions = new HashMap<>();
    positions.put(BRONZE, bronze.version());
    TableInput.of(bronze.positions())
        .filter(input ->
            silver == null
                || !Objects.equals(silver.positions().get(input.position()), input.value()))
        .forEach(input -> positions.put(input.position(), input.value()));
    return positions;
  }

  private List<DataFile> unread(TableSnapshot bronze, @Nullable TableSnapshot silver) {
    long position = silver == null ? -1 : silver.positions().getOrDefault(BRONZE, -1L);
    return position == bronze.version() ? List.of() : ports.tables().addedAfter(bronze, position);
  }

  private static boolean isWithin(DataFile file, DateRange range) {
    LocalDate day = LocalDate.parse(Objects.requireNonNull(file.partition().get("date")));
    return !day.isBefore(range.from()) && !day.isAfter(range.to());
  }

  private static List<String> paths(List<DataFile> files) {
    return files.stream().map(DataFile::path).toList();
  }

  private static void require(LakeDataset dataset, List<LakeColumn> columns) {
    Set<String> names = columns.stream().map(LakeColumn::name).collect(Collectors.toSet());
    List<String> needed = new ArrayList<>(dataset.key());
    String latest = dataset.latestBy();
    if (latest != null) {
      needed.add(latest);
      if (!columns.contains(new LakeColumn(latest, ColumnType.TIMESTAMP))) {
        throw new StepFailedException("The column " + latest + " is no time", null);
      }
    }
    needed.removeAll(names);
    if (!needed.isEmpty()) {
      throw new StepFailedException("The records have no column " + needed.getFirst(), null);
    }
  }

  /** What the table has already stays in its place, and new columns follow. */
  private static List<LakeColumn> columns(List<LakeColumn> before, List<LakeColumn> incoming) {
    Map<String, LakeColumn> all = new LinkedHashMap<>();
    before.forEach(column -> all.put(column.name(), column));
    incoming.forEach(column -> all.put(column.name(), column));
    List.of(MergeSql.CHANGED_AT, MergeSql.RECEIVED_AT, MergeSql.POSITION)
        .forEach(column -> all.put(column.name(), column));
    return List.copyOf(all.values());
  }

  /** Files that are written anew even if none of their rows changes. */
  private static List<String> rewritten(@Nullable TableSnapshot silver, List<LakeColumn> columns) {
    if (silver == null) {
      return List.of();
    }
    if (!new HashSet<>(columns).containsAll(silver.columns())) {
      // The reviewed file gives a column another type.
      return paths(silver.files());
    }
    List<DataFile> small =
        silver.files().stream().filter(file -> file.bytes() < SMALL_BYTES).toList();
    return small.size() > MAX_SMALL_FILES ? paths(small) : List.of();
  }

  private void commit(
      LakeDataset dataset,
      @Nullable TableSnapshot silver,
      EngineResult result,
      List<LakeColumn> columns,
      Map<String, Long> positions) {
    Set<String> touched =
        Objects.requireNonNull(result.lists().get("touched")).stream()
            .map(List::getFirst)
            .collect(Collectors.toSet());
    List<Long> counts =
        Objects.requireNonNull(result.lists().get("counts")).getFirst().stream()
            .map(Long::valueOf)
            .toList();
    TableChange change =
        new TableChange(
            "MERGE",
            columns,
            Map.of("owner", dataset.owner(), "description", dataset.description()),
            result.files(),
            silver == null
                ? List.of()
                : silver.files().stream().filter(file -> touched.contains(file.path())).toList(),
            positions);
    if (change.added().isEmpty() && change.removed().isEmpty() && positions.isEmpty()) {
      return;
    }
    if (!ports.tables().commit(dataset.silver(), silver, change)) {
      throw new StepFailedException("Somebody else changed the table at the same time", null);
    }
    ports.metrics().merged(dataset.name(), counts.get(0), counts.get(1), counts.get(2));
    if (counts.get(2) > 0) {
      LOG.atWarn()
          .addKeyValue("dataset.name", dataset.name().value())
          .addKeyValue("record.count", counts.get(2))
          .log("records do not fit the types of their columns and were left out");
    }
  }
}
