package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.StoredObject;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.TableName;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The files of the logs in the lake; what they mean is the matter of {@link DeltaState}. */
final class DeltaLog {

  static final String REPLACES = "replaces";
  static final String FOLDER = "_delta_log/";
  static final String CHECKPOINT = ".checkpoint.parquet";
  private static final Pattern LOG_FILE =
      Pattern.compile("(\\d{20})(\\.json|\\.checkpoint\\.parquet)");

  private final LakeStore lake;
  private final JsonMapper json;

  /**
   * A data file.
   *
   * @param replaces the key of the file that had its rows before; absent when they are new
   */
  record Added(String path, @Nullable String replaces) {}

  /** The versions of a table that the lake has as files of the log. */
  record Files(NavigableSet<Long> versions, NavigableSet<Long> checkpoints) {}

  /** Reads logs from the lake. */
  DeltaLog(LakeStore lake, JsonMapper json) {
    this.lake = lake;
    this.json = json;
  }

  /** The files of a log among the objects. */
  static Files files(List<StoredObject> objects) {
    Files files = new Files(new TreeSet<>(), new TreeSet<>());
    for (StoredObject object : objects) {
      Matcher name = LOG_FILE.matcher(object.key().substring(object.key().lastIndexOf('/') + 1));
      if (name.matches()) {
        (name.group(2).equals(CHECKPOINT) ? files.checkpoints() : files.versions())
            .add(Long.valueOf(name.group(1)));
      }
    }
    return files;
  }

  /** The files of the log of the table. */
  Files files(TableName table) {
    return files(lake.objects(table.folder() + FOLDER));
  }

  /** The key of a file of the log. */
  static String key(TableName table, long version, String ending) {
    return "%s%s%020d%s".formatted(table.folder(), FOLDER, version, ending);
  }

  /** The actions of the version, one in each line. */
  Stream<String> lines(TableName table, long version) {
    return new String(content(key(table, version, ".json")), StandardCharsets.UTF_8).lines();
  }

  /** A file of a log. */
  byte[] content(String key) {
    return lake.read(key)
        .orElseThrow(() -> new StepFailedException("The log of a table has a gap: " + key, null));
  }

  /** The data files that the version added. */
  List<Added> added(TableName table, long version) {
    return lines(table, version)
        .map(json::readTree)
        .map(action -> action.path("add"))
        .filter(JsonNode::isObject)
        .map(add -> {
          String replaced = add.path("tags").path(REPLACES).asString("");
          return new Added(
              table.folder() + add.required("path").asString(),
              replaced.isEmpty() ? null : table.folder() + replaced);
        })
        .toList();
  }

  /** Whether the name is one of the log of an earlier version. */
  static boolean isBefore(String logFile, long version) {
    Matcher name = LOG_FILE.matcher(logFile);
    return name.matches() && Long.parseLong(name.group(1)) < version;
  }
}
