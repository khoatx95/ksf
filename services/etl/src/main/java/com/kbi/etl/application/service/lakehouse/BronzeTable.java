package com.kbi.etl.application.service.lakehouse;

import com.kbi.etl.application.model.command.TableChange;
import com.kbi.etl.application.model.result.BronzeRecord;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.LakeObject;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.TableName;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** Adds records to the table with received records. Many may add at the same time. */
final class BronzeTable {

  /** Whoever adds waits for no lock, so with others at work it may need to try again. */
  private static final int MAX_ATTEMPTS = 20;

  private final LakehousePorts ports;

  BronzeTable(LakehousePorts ports) {
    this.ports = ports;
  }

  /**
   * Adds what {@code change} makes of the current version, which is absent at first; nothing when
   * it makes nothing.
   */
  void append(TableName table, Function<Optional<TableSnapshot>, Optional<TableChange>> change) {
    for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
      Optional<TableSnapshot> current = ports.tables().find(table);
      Optional<TableChange> next = change.apply(current);
      if (next.isEmpty() || ports.tables().commit(table, current.orElse(null), next.get())) {
        return;
      }
    }
    throw new StepFailedException("The table " + table.name() + " changes all the time", null);
  }

  /** Stores the records as one file of the source and day. */
  DataFile store(
      TableName table, String source, LocalDate day, String name, List<BronzeRecord> records) {
    Map<String, String> partition = Map.of("source", source, "date", day.toString());
    String key = table.folder() + "source=" + source + "/date=" + day + "/" + name + ".parquet";
    LakeObject stored = ports.lake().put(key, ports.files().write(records));
    return new DataFile(key, partition, stored.bytes(), records.size());
  }
}
