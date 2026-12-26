package com.kbi.etl.application.service.deletion;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.model.result.ExtractionManifest;
import com.kbi.etl.application.model.result.RuleResult;
import com.kbi.etl.application.service.deletion.StoreKeeper.Erased;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.DataCare;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.ErasureRequest;
import com.kbi.etl.domain.model.GoldTable;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.domain.model.Layer;
import com.kbi.etl.domain.model.Person;
import com.kbi.etl.domain.model.TableName;
import com.kbi.etl.support.DataCares;
import com.kbi.etl.support.Lakehouse;
import com.kbi.etl.support.MutableClock;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("PRD-023: deletion from the files and tables of the lake")
class LakeDeletionTest {

  private static final Duration MONTH = Duration.ofDays(30);
  private static final TableName BRONZE = new TableName(Layer.BRONZE, "people");
  private static final TableName SILVER = new TableName(Layer.SILVER, "people");
  private static final TableName GOLD = new TableName(Layer.GOLD, "people-seen");
  private static final String SCHEMA =
      """
      {"type":"object","properties":{"id":{"type":"string"},"city":{"type":"string"}}}
      """;

  @TempDir Path folder;

  private static LakeDataset people(@Nullable LocalDate retiredOn) {
    return new LakeDataset(
        new DatasetName("people"),
        "owner",
        "People of the test.",
        List.of("id"),
        null,
        Map.of(),
        Set.of(),
        List.of(
            new GoldTable(
                "people-seen",
                "owner",
                "Who was seen.",
                List.of(new LakeColumn("who", ColumnType.STRING)),
                false,
                Map.of("person", "who"),
                "select id as who from silver")),
        new DataCare(DataCares.rules("city"), Map.of("person", "id"), retiredOn));
  }

  private static String person(String id, String city) {
    return "{\"id\":\"" + id + "\",\"city\":\"" + city + "\"}";
  }

  private Lakehouse filled(@Nullable LocalDate retiredOn) throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder, people(retiredOn));
    lakehouse.schema("crm", "people", 1, SCHEMA);
    lakehouse.complete(
        lakehouse.extracted("crm", "people", 1, person("7", "Bonn"), person("8", "Rome")));
    lakehouse.transform("people");
    // A later version of the person, so that the first one is in an older version of the tables.
    lakehouse.complete(lakehouse.extracted("crm", "people", 1, person("7", "Oslo")));
    lakehouse.transform("people");
    return lakehouse;
  }

  private static ErasureTask task(Lakehouse lakehouse, String identifier) {
    Instant now = lakehouse.clock.instant();
    return new ErasureTask(
        new ErasureRequest(UUID.randomUUID(), "person", now, "admin", null, List.of()),
        new Person("person", identifier),
        now);
  }

  private static LakeTableKeeper tables(Lakehouse lakehouse) {
    return new LakeTableKeeper(lakehouse.ports, lakehouse.engine, MONTH);
  }

  private static RawFileKeeper files(Lakehouse lakehouse) {
    return new RawFileKeeper(lakehouse.ports, lakehouse.inputs, MONTH);
  }

  private static List<List<String>> rows(Lakehouse lakehouse, TableName table, String column) {
    return lakehouse.rows(table, "select " + column + " from t order by 1");
  }

  @Test
  @DisplayName("AC-005: nothing of an erased person is in any version of any table")
  void erasesFromTables() throws IOException {
    Lakehouse lakehouse = filled(null);
    ErasureTask task = task(lakehouse, "7");
    LakeTableKeeper keeper = tables(lakehouse);

    // Reporting changes nothing.
    Erased reported = keeper.erase(task, false);
    assertThat(reported.records()).isGreaterThanOrEqualTo(4);
    assertThat(reported.isClean()).isFalse();
    assertThat(rows(lakehouse, SILVER, "id")).containsExactly(List.of("7"), List.of("8"));

    assertThat(keeper.erase(task, true)).isEqualTo(reported);
    assertThat(keeper.erase(task, true)).isEqualTo(new Erased(0, true));
    assertThat(rows(lakehouse, BRONZE, "payload")).containsExactly(List.of(person("8", "Rome")));
    assertThat(rows(lakehouse, SILVER, "id")).containsExactly(List.of("8"));
    assertThat(rows(lakehouse, GOLD, "who")).containsExactly(List.of("8"));
    // Nor is the person in a file of an older version.
    List<String> stored =
        lakehouse.lake.list(SILVER.folder()).stream()
            .filter(key -> key.endsWith(".parquet") && !key.contains("/_delta_log/"))
            .toList();
    assertThat(
            lakehouse
                .engine
                .run(
                    EngineJob.question(
                        List.of(
                            new EngineJob.Table(
                                "t",
                                lakehouse.tables.find(SILVER).orElseThrow().columns(),
                                stored)),
                        List.of(new EngineJob.Query("ids", "select distinct id from t"))))
                .lists())
        .containsEntry("ids", List.of(List.of("8")));
  }

  @Test
  @DisplayName("FR-007: records that were not merged yet are merged once after the erasure")
  void keepsUnreadRecords() throws IOException {
    Lakehouse lakehouse = filled(null);
    lakehouse.complete(
        lakehouse.extracted("crm", "people", 1, person("7", "Lima"), person("9", "Lima")));
    // Bronze has the run after this, and silver has not.
    lakehouse.failedAttempts = 0;
    ErasureTask task = task(lakehouse, "7");
    tables(lakehouse).erase(task, true);
    files(lakehouse).erase(task, true);

    lakehouse.transform("people");

    assertThat(rows(lakehouse, SILVER, "id")).containsExactly(List.of("8"), List.of("9"));
    assertThat(rows(lakehouse, GOLD, "who")).containsExactly(List.of("8"), List.of("9"));
  }

  @Test
  @DisplayName("FR-007: a record that broke its contract is found by the text of the identifier")
  void erasesFromBrokenRecords() throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder);
    lakehouse.send("customers", "crm", "{\"customer_id\":{\"id\":\"c-7\"}}");
    lakehouse.send("customers", "crm", "{\"customer_id\":{\"id\":\"c-8\"}}");
    Instant now = lakehouse.clock.instant();
    ErasureTask task =
        new ErasureTask(
            new ErasureRequest(UUID.randomUUID(), "customer", now, "admin", null, List.of()),
            new Person("customer", "c-7"),
            now);

    assertThat(tables(lakehouse).erase(task, true).records()).isEqualTo(1);

    assertThat(
            lakehouse.rows(
                new TableName(Layer.BRONZE, "customers"), "select payload like '%c-8%' from t"))
        .containsExactly(List.of("true"));
  }

  @Test
  @DisplayName("FR-007: the files of extractions are written anew, and their runs stay loadable")
  void erasesFromFiles() throws IOException {
    Lakehouse lakehouse = filled(null);
    // What a run left that was given up two days ago, and what one writes now.
    final ExtractionManifest abandoned =
        lakehouse.extracted("crm", "people", 1, person("7", "Kyiv"), person("8", "Kyiv"));
    lakehouse.clock.advance(Duration.ofDays(2));
    final ExtractionManifest running = lakehouse.extracted("crm", "people", 1, person("7", "Riga"));
    ErasureTask task = task(lakehouse, "7");
    RawFileKeeper keeper = files(lakehouse);

    assertThat(keeper.erase(task, false)).isEqualTo(new Erased(3, false));
    assertThat(keeper.erase(task, true)).isEqualTo(new Erased(3, false));
    // The run that is not finished is looked at again.
    assertThat(keeper.erase(task, true)).isEqualTo(new Erased(0, false));
    assertThat(lakehouse.lake.list(lakehouse.folder("crm", abandoned.runId()))).isEmpty();

    lakehouse.complete(running);
    assertThat(keeper.erase(task, true)).isEqualTo(new Erased(1, false));
    assertThat(keeper.erase(task, true)).isEqualTo(new Erased(0, true));

    // Whoever loads all runs again gets the others.
    lakehouse.lake.list("bronze/").forEach(lakehouse.lake::delete);
    lakehouse.lake.list("silver/").forEach(lakehouse.lake::delete);
    lakehouse.lake.list("gold/").forEach(lakehouse.lake::delete);
    lakehouse.transform("people");
    assertThat(rows(lakehouse, SILVER, "id")).containsExactly(List.of("8"));
    assertThat(lakehouse.quality.of("people", RuleResult.COMPLETE_RUN).isMet()).isTrue();
  }

  @Test
  @DisplayName("AC-004: received records older than 30 days are gone, and typed tables stay")
  void expiresReceivedRecords() throws IOException {
    Lakehouse lakehouse = filled(null);
    lakehouse.lake.put("work/abandoned", new byte[1]);
    lakehouse.clock.advance(Duration.ofDays(29));
    Instant now = lakehouse.clock.instant();
    assertThat(tables(lakehouse).expire(now, true)).isZero();
    assertThat(files(lakehouse).expire(now, true)).isZero();

    lakehouse.clock.advance(Duration.ofDays(2));
    now = lakehouse.clock.instant();
    assertThat(tables(lakehouse).expire(now, false)).isEqualTo(3);
    assertThat(files(lakehouse).expire(now, false)).isEqualTo(5);
    assertThat(rows(lakehouse, BRONZE, "payload")).hasSize(3);

    assertThat(tables(lakehouse).expire(now, true)).isEqualTo(3);
    assertThat(files(lakehouse).expire(now, true)).isEqualTo(5);
    assertThat(lakehouse.tables.find(BRONZE).orElseThrow().files()).isEmpty();
    assertThat(lakehouse.lake.list(BRONZE.folder())).allMatch(key -> key.contains("/_delta_log/"));
    assertThat(lakehouse.lake.list("raw/")).isEmpty();
    lakehouse.transform("people");
    assertThat(rows(lakehouse, SILVER, "id")).containsExactly(List.of("7"), List.of("8"));
  }

  @Test
  @DisplayName("FR-006: a retired dataset is deleted from the day that its file names")
  void deletesRetiredDatasets() throws IOException {
    Lakehouse lakehouse =
        filled(LocalDate.ofInstant(new MutableClock().instant(), ZoneOffset.UTC).plusDays(1));
    assertThat(tables(lakehouse).expire(lakehouse.clock.instant(), true)).isZero();

    lakehouse.clock.advance(Duration.ofDays(1));
    assertThat(tables(lakehouse).expire(lakehouse.clock.instant(), true)).isEqualTo(7);
    assertThat(files(lakehouse).expire(lakehouse.clock.instant(), true)).isEqualTo(4);
    assertThat(lakehouse.lake.list("")).isEmpty();
  }
}
