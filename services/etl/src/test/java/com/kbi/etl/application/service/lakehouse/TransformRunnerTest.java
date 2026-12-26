package com.kbi.etl.application.service.lakehouse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.application.model.result.ExtractionManifest;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.domain.model.Layer;
import com.kbi.etl.domain.model.TableName;
import com.kbi.etl.support.DataCares;
import com.kbi.etl.support.Lakehouse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TransformRunnerTest {

  private static final String SCHEMA =
      """
      {"type":"object","properties":{"orderId":{"type":"string"},"status":{"type":"string"},
       "amountCents":{"type":"integer"},"currency":{"type":"string"},
       "occurredAt":{"type":"string","format":"date-time"}%s}}
      """;
  private static final TableName SILVER = new TableName(Layer.SILVER, "orders");
  private static final TableName GOLD = new TableName(Layer.GOLD, "order-totals");
  private static final String ROWS = "select orderId, status, amountCents from t order by orderId";

  private static final TableName CUSTOMERS = new TableName(Layer.SILVER, "customers");
  private static final String CITIES = "select customer_id, city from t order by customer_id";

  @TempDir Path folder;

  private static String order(String id, String status, int cents, String minute) {
    return ("{\"orderId\":\"%s\",\"status\":\"%s\",\"amountCents\":%d,\"currency\":\"EUR\","
            + "\"occurredAt\":\"2026-12-26T09:%s:00Z\"}")
        .formatted(id, status, cents, minute);
  }

  private static String customer(String operation, long at, int id, String city) {
    String row =
        ("{\"customer_id\":%d,\"name\":\"A\",\"email\":\"***\",\"city\":\"%s\","
                + "\"updated_at\":\"2026-12-26T09:30:00Z\"}")
            .formatted(id, city);
    boolean isDelete = operation.equals("d");
    return ("{\"op\":\"%s\",\"before\":%s,\"after\":%s,"
            + "\"source\":{\"connector\":\"postgresql\",\"ts_ms\":%d,\"lsn\":1,"
            + "\"table\":\"customers\"}}")
        .formatted(operation, isDelete ? row : "null", isDelete ? "null" : row, at);
  }

  @Test
  @DisplayName("AC-003, FR-005: duplicates and updates give one row, also after a second run")
  void mergesBatchAndStream() throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder);
    lakehouse.schema("erp", "orders", 1, SCHEMA.formatted(""));
    lakehouse.complete(
        lakehouse.extracted(
            "erp",
            "orders",
            1,
            order("o-1", "PLACED", 100, "10"),
            order("o-1", "PLACED", 100, "10"),
            order("o-2", "PAID", 250, "20")));
    lakehouse.sendAt(
        "orders",
        "shop",
        lakehouse.clock.instant(),
        order("o-1", "PAID", 100, "30"),
        // An older state that arrives later changes nothing.
        order("o-2", "PLACED", 200, "05"),
        order("o-3", "PLACED", 70, "40"));

    lakehouse.transform("orders");

    assertThat(lakehouse.rows(SILVER, ROWS))
        .containsExactly(
            List.of("o-1", "PAID", "100"),
            List.of("o-2", "PAID", "250"),
            List.of("o-3", "PLACED", "70"));
    assertThat(lakehouse.rows(GOLD, "select status, orders, amount_cents from t order by status"))
        .containsExactly(List.of("PAID", "2", "350"), List.of("PLACED", "1", "70"));
    assertThat(lakehouse.counted("rows-merged", "orders")).isEqualTo(3);
    long silver = lakehouse.tables.find(SILVER).orElseThrow().version();
    long gold = lakehouse.tables.find(GOLD).orElseThrow().version();
    final long bronze =
        lakehouse.tables.find(LakeDataset.bronze(Lakehouse.ORDERS)).orElseThrow().version();

    lakehouse.transform("orders");

    assertThat(lakehouse.tables.find(SILVER).orElseThrow().version()).isEqualTo(silver);
    assertThat(lakehouse.tables.find(GOLD).orElseThrow().version()).isEqualTo(gold);
    assertThat(lakehouse.tables.find(LakeDataset.bronze(Lakehouse.ORDERS)).orElseThrow().version())
        .isEqualTo(bronze);
  }

  @Test
  @DisplayName("AC-003: a deleted row disappears, and one that comes back is there again")
  void appliesDeletes() throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder);
    lakehouse.send("customers", "shop-db", customer("r", 1000, 1, "Hanoi"));
    lakehouse.send("customers", "shop-db", customer("c", 2000, 2, "Hue"));
    lakehouse.transform("customers");
    assertThat(lakehouse.rows(CUSTOMERS, CITIES))
        .containsExactly(List.of("1", "Hanoi"), List.of("2", "Hue"));

    lakehouse.send("customers", "shop-db", customer("u", 3000, 1, "Da Nang"));
    lakehouse.send("customers", "shop-db", customer("d", 4000, 1, "Da Nang"));
    lakehouse.send("customers", "shop-db", customer("d", 4000, 3, "Hue"));
    lakehouse.transform("customers");
    assertThat(lakehouse.rows(CUSTOMERS, CITIES)).containsExactly(List.of("2", "Hue"));
    assertThat(lakehouse.counted("rows-deleted", "customers")).isEqualTo(1);

    lakehouse.send("customers", "shop-db", customer("c", 5000, 1, "Vinh"));
    lakehouse.transform("customers");
    assertThat(lakehouse.rows(CUSTOMERS, CITIES))
        .containsExactly(List.of("1", "Vinh"), List.of("2", "Hue"));
  }

  @Test
  @DisplayName("AC-002: a run without a manifest and one with a changed file are not loaded")
  void loadsOnlyCompleteRuns() throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder);
    lakehouse.schema("erp", "orders", 1, SCHEMA.formatted(""));
    final ExtractionManifest unfinished =
        lakehouse.extracted("erp", "orders", 1, order("o-1", "PLACED", 1, "10"));
    ExtractionManifest changed =
        lakehouse.extracted("erp", "orders", 1, order("o-2", "PLACED", 1, "10"));
    lakehouse.complete(changed);
    String part = lakehouse.folder("erp", changed.runId()) + changed.parts().getFirst().name();
    final byte[] intact = lakehouse.lake.read(part).orElseThrow();
    lakehouse.lake.put(part, "changed".getBytes(StandardCharsets.UTF_8));
    lakehouse.complete(lakehouse.extracted("erp", "orders", 1, order("o-3", "PLACED", 1, "10")));

    lakehouse.transform("orders");

    assertThat(lakehouse.rows(SILVER, "select orderId from t")).containsExactly(List.of("o-3"));
    assertThat(lakehouse.counted("batches-refused", "orders")).isEqualTo(1);

    lakehouse.lake.put(part, intact);
    lakehouse.complete(unfinished);
    lakehouse.transform("orders");
    assertThat(lakehouse.rows(SILVER, "select orderId from t order by orderId"))
        .containsExactly(List.of("o-1"), List.of("o-2"), List.of("o-3"));
  }

  @Test
  @DisplayName("FR-007: a new column flows through and is null in older rows")
  void addsColumn() throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder);
    lakehouse.send("orders", "shop", order("o-1", "PLACED", 1, "10"));
    lakehouse.schema("erp", "orders", 1, SCHEMA.formatted(""));
    lakehouse.complete(lakehouse.extracted("erp", "orders", 1, order("o-2", "PLACED", 1, "10")));
    lakehouse.transform("orders");

    lakehouse.schema("erp", "orders", 2, SCHEMA.formatted(",\"express\":{\"type\":\"boolean\"}"));
    lakehouse.complete(
        lakehouse.extracted(
            "erp", "orders", 2, order("o-3", "PAID", 1, "20").replace("}", ",\"express\":true}")));
    lakehouse.transform("orders");

    assertThat(lakehouse.rows(SILVER, "select orderId, express from t order by orderId"))
        .containsExactly(List.of("o-1", "null"), List.of("o-2", "null"), List.of("o-3", "true"));
  }

  @ParameterizedTest
  @CsvSource({
    "'\"amountCents\":{\"type\":\"integer\"},', '', removed",
    "'\"amountCents\":{\"type\":\"integer\"}', '\"amountCents\":{\"type\":\"string\"}', STRING"
  })
  @DisplayName("AC-005: a removed or retyped column stops its dataset and keeps the last version")
  void stopsAtIncompatibleSchema(String before, String after, String reason) throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder);
    lakehouse.schema("erp", "orders", 1, SCHEMA.formatted(""));
    lakehouse.complete(lakehouse.extracted("erp", "orders", 1, order("o-1", "PLACED", 1, "10")));
    lakehouse.transform("orders");

    lakehouse.schema("erp", "orders", 2, SCHEMA.formatted("").replace(before, after));
    lakehouse.complete(lakehouse.extracted("erp", "orders", 2, order("o-2", "PAID", 1, "20")));

    assertThatThrownBy(() -> lakehouse.transform("orders"))
        .isInstanceOf(StepFailedException.class)
        .hasMessageContaining("amountCents")
        .hasMessageContaining(reason);
    assertThat(lakehouse.rows(SILVER, "select orderId from t")).containsExactly(List.of("o-1"));
    lakehouse.send("shipments", "acme", shipment());
    lakehouse.transform("shipments");
    assertThat(lakehouse.rows(new TableName(Layer.GOLD, "shipment-states"), "select state from t"))
        .containsExactly(List.of("DELIVERED"));
  }

  private static String shipment() {
    return "{\"shipmentId\":\"s-1\",\"orderId\":\"o-1\",\"state\":\"DELIVERED\","
        + "\"occurredAt\":\"2026-12-26T09:30:00Z\"}";
  }

  @Test
  @DisplayName("FR-007: a reviewed file can give a column another type and let one go")
  void acceptsReviewedChange() throws IOException {
    LakeDataset asIs = dataset(Map.of(), Set.of());
    Lakehouse before = new Lakehouse(folder, asIs);
    before.schema(
        "erp",
        "readings",
        1,
        "{\"properties\":{\"id\":{\"type\":\"integer\"},\"a\":{\"type\":\"integer\"},"
            + "\"b\":{\"type\":\"string\"}}}");
    before.complete(before.extracted("erp", "readings", 1, "{\"id\":1,\"a\":7,\"b\":\"x\"}"));
    before.transform("readings");

    Lakehouse after =
        before.with(dataset(Map.of("a", new ColumnType("DECIMAL(10,2)")), Set.of("b")));
    after.schema(
        "erp",
        "readings",
        2,
        "{\"properties\":{\"id\":{\"type\":\"integer\"},\"a\":{\"type\":\"number\"}}}");
    after.complete(after.extracted("erp", "readings", 2, "{\"id\":2,\"a\":1.25}"));
    after.transform("readings");

    assertThat(
            after.rows(
                new TableName(Layer.SILVER, "readings"), "select id, a, b from t order by id"))
        .containsExactly(List.of("1", "7.00", "x"), List.of("2", "1.25", "null"));
  }

  private static LakeDataset dataset(Map<String, ColumnType> types, Set<String> retired) {
    return new LakeDataset(
        new DatasetName("readings"),
        "owner",
        "Readings of the test.",
        List.of("id"),
        null,
        types,
        retired,
        List.of(),
        DataCares.of("id", Map.of()));
  }

  @Test
  @DisplayName("FR-003: a value that does not fit its type is counted and left out")
  void refusesUntypedValues() throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder);
    lakehouse.schema("erp", "orders", 1, SCHEMA.formatted(""));
    lakehouse.complete(
        lakehouse.extracted(
            "erp",
            "orders",
            1,
            order("o-1", "PLACED", 1, "10")
                .replace("\"amountCents\":1", "\"amountCents\":\"much\""),
            "{\"status\":\"PAID\"}",
            order("o-2", "PLACED", 1, "10").replace(":1,", ":1.0,")));
    // Broken events stay in the lake, but only there.
    lakehouse.send("orders", "shop", "no JSON");
    lakehouse.transform("orders");

    assertThat(lakehouse.rows(SILVER, ROWS)).containsExactly(List.of("o-2", "PLACED", "1"));
    assertThat(lakehouse.counted("rows-refused", "orders")).isEqualTo(2);
    assertThat(
            lakehouse.rows(
                LakeDataset.bronze(Lakehouse.ORDERS),
                "select payload, violation from t where violation is not null"))
        .containsExactly(List.of("no JSON", "NOT_JSON"));
  }

  @Test
  @DisplayName("FR-008: a backfill merges what was received on the days once more")
  void mergesDaysAgain() throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder);
    Instant yesterday = lakehouse.clock.instant().minus(Duration.ofDays(1));
    lakehouse.sendAt("orders", "shop", yesterday, order("o-1", "PLACED", 1, "10"));
    lakehouse.transform("orders");
    long first = lakehouse.tables.find(SILVER).orElseThrow().version();
    lakehouse.send("orders", "shop", order("o-1", "PAID", 1, "20"));
    lakehouse.transform("orders");
    TableService service = new TableService(lakehouse.ports, Lakehouse.audit());

    service.restore(Lakehouse.operator(), SILVER, first);
    lakehouse.transform("orders");
    assertThat(lakehouse.rows(SILVER, "select status from t")).containsExactly(List.of("PLACED"));

    LocalDate today = LocalDate.ofInstant(lakehouse.clock.instant(), ZoneOffset.UTC);
    lakehouse.transform("orders", new DateRange(today, today));
    assertThat(lakehouse.rows(SILVER, "select status from t")).containsExactly(List.of("PAID"));
    assertThat(lakehouse.rows(GOLD, "select status, orders from t"))
        .containsExactly(List.of("PAID", "1"));
  }

  @Test
  @DisplayName("NFR-003: many small files are put together, and no key is there twice")
  void compactsSmallFiles() throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder);
    for (int i = 0; i < 25; i++) {
      lakehouse.send("orders", "shop", order("o-" + i, "PLACED", 1, "10"));
      lakehouse.transform("orders");
    }

    TableSnapshot silver = lakehouse.tables.find(SILVER).orElseThrow();
    assertThat(silver.files()).hasSizeLessThan(22);
    assertThat(silver.records()).isEqualTo(25);
    assertThat(lakehouse.rows(SILVER, "select count(distinct orderId) from t"))
        .containsExactly(List.of("25"));
  }

  @Test
  @DisplayName("Only the last failed attempt of a run is counted")
  void countsFailedRuns() throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder);
    lakehouse.schema("erp", "orders", 1, "{\"properties\":{\"no-column\":{}}}");
    lakehouse.complete(lakehouse.extracted("erp", "orders", 1, "{}"));

    lakehouse.failedAttempts = 1;
    assertThatThrownBy(() -> lakehouse.transform("orders"))
        .isInstanceOf(StepFailedException.class)
        .hasMessageContaining("no-column");
    assertThat(lakehouse.counted("runs-failed", "orders")).isZero();

    lakehouse.failedAttempts = 2;
    assertThatThrownBy(() -> lakehouse.transform("orders")).isInstanceOf(StepFailedException.class);
    assertThat(lakehouse.counted("runs-failed", "orders")).isEqualTo(1);
    assertThatThrownBy(() -> lakehouse.transform("unknown"))
        .isInstanceOf(StepFailedException.class)
        .hasMessageContaining("unknown");
  }
}
