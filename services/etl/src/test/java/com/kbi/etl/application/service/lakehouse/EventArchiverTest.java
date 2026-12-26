package com.kbi.etl.application.service.lakehouse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.kbi.etl.application.model.command.RawMessage;
import com.kbi.etl.application.model.command.ReceivedEvent;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.domain.model.TableName;
import com.kbi.etl.support.Lakehouse;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EventArchiverTest {

  private static final TableName BRONZE = LakeDataset.bronze(Lakehouse.ORDERS);
  private static final Instant AT = Instant.parse("2026-12-26T23:59:59Z");

  @TempDir Path folder;

  private Lakehouse lakehouse;

  @BeforeEach
  void open() throws IOException {
    lakehouse = new Lakehouse(folder);
  }

  private static RawMessage message(
      int partition, long offset, @Nullable String source, Instant receivedAt) {
    String body =
        ("{\"orderId\":\"%d-%d\",\"status\":\"PAID\",\"amountCents\":1,"
                + "\"currency\":\"EUR\",\"occurredAt\":\"2026-12-26T10:30:00+01:00\"}")
            .formatted(partition, offset);
    return new RawMessage(
        new ReceivedEvent(
            Lakehouse.ORDERS, partition, offset, "key", body, source, "id", receivedAt),
        body);
  }

  private static List<RawMessage> messages(int partition, int from, int to) {
    return IntStream.range(from, to)
        .mapToObj(offset -> message(partition, offset, "shop", AT))
        .toList();
  }

  private List<List<String>> places() {
    return lakehouse.rows(BRONZE, "select origin, position from t order by all");
  }

  @Test
  @DisplayName("FR-001: messages that are read again after a failure are stored once")
  void storesEachMessageOnce() {
    lakehouse.archive(Lakehouse.ORDERS, messages(0, 0, 5));
    lakehouse.archive(Lakehouse.ORDERS, messages(0, 0, 5));
    long version = lakehouse.tables.find(BRONZE).orElseThrow().version();
    assertThat(version).isZero();
    assertThat(lakehouse.next("orders")).isEqualTo(5);

    lakehouse.archive(Lakehouse.ORDERS, messages(0, 3, 8));

    assertThat(places()).hasSize(8).doesNotHaveDuplicates();
    assertThat(lakehouse.next("orders")).isEqualTo(8);
  }

  @Test
  @DisplayName("Two containers that hold the same messages store them once")
  void letsWritersCompete() throws Exception {
    try (ExecutorService threads = Executors.newFixedThreadPool(4)) {
      List<Future<?>> running = new ArrayList<>();
      for (int writer = 0; writer < 4; writer++) {
        int partition = writer / 2;
        running.add(
            threads.submit(() -> {
              for (int batch = 0; batch < 5; batch++) {
                lakehouse.archive(
                    Lakehouse.ORDERS, messages(partition, batch * 10, batch * 10 + 10));
              }
            }));
      }
      for (Future<?> writer : running) {
        writer.get();
      }
    }

    assertThat(places()).hasSize(100).doesNotHaveDuplicates();
  }

  @Test
  @DisplayName("FR-001: files are divided by source and day; an unknown source has a place too")
  void dividesBySourceAndDay() {
    lakehouse.archive(
        Lakehouse.ORDERS,
        List.of(
            message(0, 0, "shop", AT),
            message(0, 1, "shop", AT.plusSeconds(1)),
            message(0, 2, null, AT),
            message(0, 3, "../other", AT)));

    assertThat(lakehouse.tables.find(BRONZE).orElseThrow().files())
        .extracting(DataFile::partition, DataFile::records)
        .containsExactlyInAnyOrder(
            tuple(Map.of("source", "shop", "date", "2026-12-26"), 1L),
            tuple(Map.of("source", "shop", "date", "2026-12-27"), 1L),
            tuple(Map.of("source", "unknown", "date", "2026-12-26"), 2L));
    assertThat(lakehouse.lake.list("bronze/orders/source=unknown/date=2026-12-26/")).hasSize(1);
  }

  @Test
  @DisplayName("The payload stays as it was, beside the record with its times in UTC")
  void keepsPayload() {
    RawMessage event = message(0, 0, "shop", AT);
    RawMessage noText =
        new RawMessage(
            new ReceivedEvent(Lakehouse.ORDERS, 0, 1, null, null, "shop", null, AT), "/w==");
    lakehouse.archive(Lakehouse.ORDERS, List.of(event, noText));

    assertThat(
            lakehouse.rows(
                BRONZE,
                "select payload, document, violation, received_at::varchar from t order by"
                    + " position"))
        .containsExactly(
            List.of(
                event.content(),
                event.content().replace("2026-12-26T10:30:00+01:00", "2026-12-26T09:30:00Z"),
                "null",
                "2026-12-26 23:59:59+00"),
            List.of("/w==", "null", "NOT_TEXT", "2026-12-26 23:59:59+00"));
  }
}
