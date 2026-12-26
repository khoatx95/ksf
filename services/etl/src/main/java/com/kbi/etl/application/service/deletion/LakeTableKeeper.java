package com.kbi.etl.application.service.deletion;

import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.application.service.deletion.StoreKeeper.Erased;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.domain.model.GoldTable;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.domain.model.Person;
import com.kbi.etl.domain.model.TableName;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/** Deletes from the tables of the lake, with their older versions. */
public final class LakeTableKeeper implements StoreKeeper {

  private final LakehousePorts ports;
  private final TableEraser eraser;
  private final Duration retention;

  /** Keeps received records for the retention, and all other tables until they are retired. */
  public LakeTableKeeper(LakehousePorts ports, TransformEngine engine, Duration retention) {
    this.ports = ports;
    this.eraser = new TableEraser(ports, engine);
    this.retention = retention;
  }

  @Override
  public String store() {
    return "lake-tables";
  }

  @Override
  public long expire(Instant now, boolean isDeleting) {
    LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
    LocalDate oldest = LocalDate.ofInstant(now.minus(retention), ZoneOffset.UTC);
    long records = 0;
    for (LakeDataset dataset : ports.design().datasets()) {
      records +=
          dataset.care().isRetired(today)
              ? tables(dataset).mapToLong(table -> drop(table, isDeleting)).sum()
              : expireReceived(dataset, oldest, isDeleting);
    }
    return records;
  }

  private static Stream<TableName> tables(LakeDataset dataset) {
    return Stream.concat(
        Stream.of(dataset.bronze(), dataset.silver()),
        dataset.gold().stream().map(GoldTable::table));
  }

  private long drop(TableName table, boolean isDeleting) {
    long records = ports.tables().find(table).map(TableSnapshot::records).orElse(0L);
    if (isDeleting) {
      ports.lake().list(table.folder()).forEach(ports.lake()::delete);
    }
    return records;
  }

  private long expireReceived(LakeDataset dataset, LocalDate oldest, boolean isDeleting) {
    List<DataFile> old =
        ports.tables().find(dataset.bronze()).stream()
            .flatMap(table -> table.files().stream())
            .filter(file ->
                LocalDate.parse(Objects.requireNonNull(file.partition().get("date")))
                    .isBefore(oldest))
            .toList();
    if (isDeleting && !old.isEmpty()) {
      eraser.remove(dataset.bronze(), old);
    }
    return old.stream().mapToLong(DataFile::records).sum();
  }

  @Override
  public Erased erase(ErasureTask task, boolean isDeleting) {
    Person person = task.person();
    long records = 0;
    for (LakeDataset dataset : ports.design().datasets()) {
      String column = dataset.care().persons().get(person.kind());
      if (column != null) {
        records +=
            eraser.erase(
                dataset.bronze(), eraser.inReceived(column, person.identifier()), isDeleting);
        records +=
            eraser.erase(dataset.silver(), eraser.inTyped(column, person.identifier()), isDeleting);
      }
      for (GoldTable gold : dataset.gold()) {
        String named = gold.persons().get(person.kind());
        if (named != null) {
          records +=
              eraser.erase(gold.table(), eraser.inTyped(named, person.identifier()), isDeleting);
        }
      }
    }
    return new Erased(records, records == 0);
  }
}
