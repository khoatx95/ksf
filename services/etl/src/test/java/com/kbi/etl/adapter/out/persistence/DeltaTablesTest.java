package com.kbi.etl.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.command.TableChange;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.model.result.TableVersion;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.Layer;
import com.kbi.etl.domain.model.TableName;
import com.kbi.etl.support.DeltaReader;
import com.kbi.etl.support.MemoryLake;
import com.kbi.etl.support.MutableClock;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class DeltaTablesTest {

  private static final TableName TABLE = new TableName(Layer.SILVER, "things");
  private static final List<LakeColumn> COLUMNS =
      List.of(
          new LakeColumn("id", ColumnType.BIGINT),
          new LakeColumn("price", new ColumnType("DECIMAL(10,2)")),
          new LakeColumn("at", ColumnType.TIMESTAMP));

  @TempDir Path folder;

  private final MutableClock clock = new MutableClock();
  private final MemoryLake lake = new MemoryLake(clock);
  private DeltaTables tables;
  private DuckDbEngine engine;

  @BeforeEach
  void open() {
    tables = new DeltaTables(lake, JsonMapper.builder().build(), clock, folder.resolve("work"));
    engine = new DuckDbEngine(lake, folder.resolve("work"), "256MB");
  }

  private List<DataFile> file(int id) {
    return engine
        .run(
            new EngineJob(
                List.of(),
                List.of(),
                List.of(),
                "select %d::bigint as id, 1.50::decimal(10,2) as price, %s as at"
                    .formatted(id, "'2026-12-26T00:00:00Z'::timestamptz"),
                TABLE.folder() + UUID.randomUUID()))
        .files();
  }

  private TableChange change(List<DataFile> added, List<DataFile> removed) {
    return new TableChange(
        "TEST", COLUMNS, Map.of("owner", "me"), added, removed, Map.of("in", 7L));
  }

  /** Commits versions 0 to {@code last}; each replaces the file of the one before. */
  private void versions(int last) {
    for (int i = 0; i <= last; i++) {
      TableSnapshot base = tables.find(TABLE).orElse(null);
      assertThat(
              tables.commit(TABLE, base, change(file(i), base == null ? List.of() : base.files())))
          .isTrue();
      clock.advance(Duration.ofHours(12));
    }
  }

  @Test
  @DisplayName("Two writers of the same version: one wins and the other changes nothing")
  void letsOneWriterWin() {
    versions(1);
    TableSnapshot base = tables.find(TABLE).orElseThrow();

    assertThat(tables.commit(TABLE, base, change(file(8), base.files()))).isTrue();
    assertThat(tables.commit(TABLE, base, change(file(9), base.files()))).isFalse();

    TableSnapshot now = tables.find(TABLE).orElseThrow();
    assertThat(now.version()).isEqualTo(2);
    assertThat(now.files()).hasSize(1);
    assertThat(now.columns()).isEqualTo(COLUMNS);
    assertThat(now.positions()).containsEntry("in", 7L);
    assertThat(now.properties()).containsEntry("owner", "me");
  }

  @Test
  @DisplayName("A table is the same with its checkpoint as with its whole log")
  void readsCheckpoints() {
    versions(25);
    TableSnapshot latest = tables.find(TABLE).orElseThrow();
    TableSnapshot tenth = tables.find(TABLE, 10).orElseThrow();
    TableSnapshot fifteenth = tables.find(TABLE, 15).orElseThrow();
    assertThat(lake.list(TABLE.folder() + "_delta_log/"))
        .anyMatch(key -> key.endsWith("20.checkpoint.parquet"));

    lake.list(TABLE.folder() + "_delta_log/").stream()
        .filter(key -> key.endsWith(".checkpoint.parquet"))
        .forEach(lake::delete);

    assertThat(tables.find(TABLE)).contains(latest);
    assertThat(tables.find(TABLE, 10)).contains(tenth);
    assertThat(tables.find(TABLE, 15)).contains(fifteenth);
    assertThat(tables.find(TABLE, 99)).isEmpty();
  }

  @Test
  @DisplayName("NFR-003: versions of 7 days stay, and what only older ones need goes")
  void keepsVersionsForWeek() {
    lake.put(TABLE.folder() + "left-behind.parquet", new byte[1]);
    versions(40);
    final int before = lake.list(TABLE.folder()).size();

    tables.tidy(TABLE, clock.instant().minus(Duration.ofDays(8)));

    // Two versions a day: 20 days have passed, and the checkpoint before the last 8 is version 20.
    assertThat(lake.list(TABLE.folder())).hasSizeLessThan(before);
    assertThat(lake.list(TABLE.folder())).noneMatch(key -> key.contains("left-behind"));
    assertThat(tables.find(TABLE, 5)).isEmpty();
    for (int version = 25; version <= 40; version++) {
      TableSnapshot kept = tables.find(TABLE, version).orElseThrow();
      assertThat(kept.files()).allMatch(file -> lake.read(file.path()).isPresent());
    }
    assertThat(tables.versions(TABLE, 3, null))
        .extracting(TableVersion::version)
        .containsExactly(40L, 39L, 38L);
    assertThat(tables.versions(TABLE, 1, 30L).getFirst().operation()).isEqualTo("TEST");
  }

  @Test
  @DisplayName("Files that came after a version are known, or all are given")
  void tellsNewFiles() {
    List<DataFile> first = file(1);
    tables.commit(TABLE, null, change(first, List.of()));
    TableSnapshot base = tables.find(TABLE).orElseThrow();
    List<DataFile> second = file(2);
    tables.commit(TABLE, base, change(second, List.of()));
    TableSnapshot now = tables.find(TABLE).orElseThrow();

    assertThat(tables.addedAfter(now, 0)).isEqualTo(second);
    assertThat(tables.addedAfter(now, -1)).hasSize(2);
    lake.delete(TABLE.folder() + "_delta_log/00000000000000000000.json");
    assertThat(tables.addedAfter(now, -1)).hasSize(2);
  }

  @ParameterizedTest
  @ValueSource(ints = {3, 12})
  @DisplayName("The library of Delta Lake reads the tables, with and without a checkpoint")
  void isReadableByDelta(int versions) throws IOException {
    versions(versions);
    Path copy = folder.resolve("copy");
    lake.copyTo(copy, TABLE.folder());

    assertThat(DeltaReader.rows(copy.resolve(TABLE.folder())))
        .containsExactly(versions + "|1.50|1798243200000000");
  }
}
