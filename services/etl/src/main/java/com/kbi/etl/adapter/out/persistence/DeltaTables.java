package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.command.TableChange;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.StoredObject;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.model.result.TableVersion;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.application.port.out.LakeTables;
import com.kbi.etl.domain.model.Layer;
import com.kbi.etl.domain.model.TableName;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tables in the format of Delta Lake. A version is a file of the log that is written only if nobody
 * wrote it before, which makes a change visible at once and to one writer only.
 */
public final class DeltaTables implements LakeTables {

  private static final Logger LOG = LoggerFactory.getLogger(DeltaTables.class);

  /** A checkpoint spares readers the log before it. */
  private static final int CHECKPOINT_INTERVAL = 10;

  /** As long as the audit trail, since the positions tell what a table was made of (PRD-023). */
  private static final Duration POSITION_RETENTION = Duration.ofDays(400);

  private final LakeStore lake;
  private final JsonMapper json;
  private final Clock clock;
  private final DeltaLog log;
  private final DeltaActions actions;
  private final DeltaCheckpoints checkpoints;
  private final DeltaStates states;

  /** Keeps tables in the lake, and uses the folder for checkpoints. */
  public DeltaTables(LakeStore lake, JsonMapper json, Clock clock, Path folder) {
    this.lake = lake;
    this.json = json;
    this.clock = clock;
    this.log = new DeltaLog(lake, json);
    this.actions = new DeltaActions(json);
    this.checkpoints = new DeltaCheckpoints(folder);
    this.states = new DeltaStates(log, checkpoints, json);
  }

  @Override
  public Optional<TableSnapshot> find(TableName table) {
    DeltaLog.Files files = log.files(table);
    return files.versions().isEmpty()
        ? Optional.empty()
        : states.at(table, files, files.versions().last()).map(DeltaState::snapshot);
  }

  @Override
  public Optional<TableSnapshot> find(TableName table, long version) {
    DeltaLog.Files files = log.files(table);
    return files.versions().contains(version)
        ? states.at(table, files, version).map(DeltaState::snapshot)
        : Optional.empty();
  }

  @Override
  public List<TableVersion> versions(TableName table, int limit, @Nullable Long before) {
    NavigableSet<Long> all = log.files(table).versions();
    return (before == null ? all : all.headSet(before, false))
        .descendingSet().stream()
            .limit(limit)
            .map(version ->
                log.lines(table, version)
                    .map(json::readTree)
                    .map(action -> action.path("commitInfo"))
                    .filter(JsonNode::isObject)
                    .findFirst()
                    .map(info ->
                        new TableVersion(
                            version,
                            Instant.ofEpochMilli(info.required("timestamp").asLong()),
                            info.required("operation").asString()))
                    .orElseThrow())
            .toList();
  }

  @Override
  public List<DataFile> addedAfter(TableSnapshot snapshot, long version) {
    TableName table = snapshot.table();
    NavigableSet<Long> existing = log.files(table).versions();
    Set<String> added = new HashSet<>();
    for (long number = version + 1; number <= snapshot.version(); number++) {
      if (!existing.contains(number)) {
        return snapshot.files();
      }
      for (DeltaLog.Added file : log.added(table, number)) {
        String replaced = file.replaces();
        if (replaced == null || added.contains(replaced)) {
          added.add(file.path());
        }
      }
    }
    return snapshot.files().stream().filter(file -> added.contains(file.path())).toList();
  }

  @Override
  public boolean commit(TableName table, @Nullable TableSnapshot base, TableChange change) {
    long now = clock.millis();
    List<String> lines = new ArrayList<>();
    lines.add(actions.info(change.operation(), now));
    if (base == null) {
      lines.add(actions.protocol());
    }
    if (base == null
        || !base.columns().equals(change.columns())
        || !base.properties().equals(change.properties())) {
      lines.add(actions.metadata(table, change.columns(), change.properties()));
    }
    change
        .positions()
        .forEach((input, position) -> lines.add(actions.position(input, position, now)));
    change.removed().forEach(file -> lines.add(actions.remove(table, file.path(), now, true)));
    change.added().forEach(file -> lines.add(actions.add(table, file, now, true)));
    return write(table, base == null ? 0 : base.version() + 1, lines);
  }

  private boolean write(TableName table, long version, List<String> lines) {
    boolean first =
        lake.putNew(
            DeltaLog.key(table, version, ".json"),
            String.join("\n", lines).getBytes(StandardCharsets.UTF_8));
    if (first && version > 0 && version % CHECKPOINT_INTERVAL == 0) {
      writeCheckpoint(table, version);
    }
    return first;
  }

  @Override
  public boolean replace(TableSnapshot base, Map<DataFile, List<DataFile>> files) {
    TableName table = base.table();
    long now = clock.millis();
    List<String> lines = new ArrayList<>();
    lines.add(actions.info("ERASE", now));
    files.forEach((old, rest) -> {
      lines.add(actions.remove(table, old.path(), now, false));
      rest.forEach(file -> lines.add(actions.substitute(table, file, old.path(), now)));
    });
    return write(table, base.version() + 1, lines);
  }

  /** The table is complete without the checkpoint, so a failure is not one of the change. */
  private void writeCheckpoint(TableName table, long version) {
    try {
      List<String> lines =
          states
              .at(table, log.files(table), version)
              .orElseThrow()
              .checkpoint(actions, clock.instant().minus(POSITION_RETENTION));
      lake.put(DeltaLog.key(table, version, DeltaLog.CHECKPOINT), checkpoints.write(lines));
      lake.put(
          table.folder() + DeltaLog.FOLDER + "_last_checkpoint",
          json.writeValueAsBytes(Map.of("version", version, "size", lines.size())));
    } catch (RuntimeException e) {
      LOG.atWarn()
          .addKeyValue("table.name", table.folder())
          .addKeyValue("table.version", version)
          .setCause(e)
          .log("a checkpoint was not written");
    }
  }

  @Override
  public void tidy(TableName table, Instant before) {
    List<StoredObject> objects = lake.objects(table.folder());
    DeltaLog.Files files = DeltaLog.files(objects);
    // The state at the time comes from the last checkpoint before it.
    long kept =
        objects.stream()
            .filter(object -> object.key().endsWith(DeltaLog.CHECKPOINT))
            .filter(object -> object.modifiedAt().isBefore(before))
            .map(object -> DeltaLog.files(List.of(object)).checkpoints().first())
            .max(Comparator.naturalOrder())
            .orElse(0L);
    Optional<DeltaState> oldest = states.at(table, files, kept);
    if (oldest.isEmpty()) {
      return;
    }
    Set<String> needed = new HashSet<>(oldest.get().paths());
    for (long version : files.versions().tailSet(kept, false)) {
      log.added(table, version).forEach(file -> needed.add(file.path()));
    }
    String logFolder = table.folder() + DeltaLog.FOLDER;
    objects.stream()
        .filter(object -> object.modifiedAt().isBefore(before))
        .map(StoredObject::key)
        .filter(key ->
            key.startsWith(logFolder)
                ? DeltaLog.isBefore(key.substring(logFolder.length()), kept)
                : !needed.contains(key))
        .forEach(lake::delete);
  }

  @Override
  public List<TableName> list(Layer layer) {
    String folder = layer.folder() + "/";
    return lake.list(folder).stream()
        .filter(key -> key.contains("/" + DeltaLog.FOLDER))
        .map(key -> key.substring(folder.length(), key.indexOf('/', folder.length())))
        .distinct()
        .sorted()
        .map(name -> new TableName(layer, name))
        .toList();
  }
}
