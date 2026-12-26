package com.kbi.etl.support;

import static io.delta.kernel.internal.util.Utils.singletonCloseableIterator;

import io.delta.kernel.Scan;
import io.delta.kernel.Snapshot;
import io.delta.kernel.data.FilteredColumnarBatch;
import io.delta.kernel.data.Row;
import io.delta.kernel.defaults.engine.DefaultEngine;
import io.delta.kernel.engine.Engine;
import io.delta.kernel.engine.FileReadResult;
import io.delta.kernel.internal.InternalScanFileUtils;
import io.delta.kernel.internal.data.ScanStateRow;
import io.delta.kernel.types.StructType;
import io.delta.kernel.utils.CloseableIterator;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.apache.hadoop.conf.Configuration;

/** Reads a table with the library of Delta Lake, which knows nothing of this service. */
public final class DeltaReader {

  private DeltaReader() {}

  /** The rows of the latest version, their values joined. */
  public static List<String> rows(Path table) throws IOException {
    Engine engine = DefaultEngine.create(new Configuration());
    Snapshot snapshot =
        io.delta.kernel.Table.forPath(engine, table.toUri().toString()).getLatestSnapshot(engine);
    Scan scan = snapshot.getScanBuilder().build();
    Row state = scan.getScanState(engine);
    StructType physical = ScanStateRow.getPhysicalDataReadSchema(state);
    List<String> rows = new ArrayList<>();
    try (CloseableIterator<FilteredColumnarBatch> files = scan.getScanFiles(engine)) {
      while (files.hasNext()) {
        try (CloseableIterator<Row> batch = files.next().getRows()) {
          while (batch.hasNext()) {
            rows.addAll(rows(engine, state, physical, batch.next()));
          }
        }
      }
    }
    return rows;
  }

  private static List<String> rows(Engine engine, Row state, StructType physical, Row file)
      throws IOException {
    List<String> rows = new ArrayList<>();
    try (CloseableIterator<FilteredColumnarBatch> data =
        Scan.transformPhysicalData(
            engine,
            state,
            file,
            engine
                .getParquetHandler()
                .readParquetFiles(
                    singletonCloseableIterator(InternalScanFileUtils.getAddFileStatus(file)),
                    physical,
                    Optional.empty())
                .map(FileReadResult::getData))) {
      while (data.hasNext()) {
        try (CloseableIterator<Row> batch = data.next().getRows()) {
          while (batch.hasNext()) {
            Row row = batch.next();
            rows.add(row.getLong(0) + "|" + row.getDecimal(1) + "|" + row.getLong(2));
          }
        }
      }
    }
    return rows;
  }
}
