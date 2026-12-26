package com.kbi.etl.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

/** What counts as read already. */
class ExtractionCursorTest {

  private static ExtractionCursor at(String marker, String... seen) {
    return new ExtractionCursor(marker, Set.of(seen));
  }

  @Test
  void ordersNumbersTimesAndText() {
    assertThat(ChangeMarkers.compare("9", "10")).isNegative();
    assertThat(ChangeMarkers.compare("2026-01-01T01:00:00+01:00", "2026-01-01T00:00:00Z")).isZero();
    assertThat(ChangeMarkers.compare("2026-01-02T00:00:00Z", "2026-01-01T23:59:59.999Z"))
        .isPositive();
    assertThat(ChangeMarkers.compare("b", "a")).isPositive();
  }

  @Test
  void coversWhatWasReadButNotOtherRecordsOfTheSameMoment() {
    ExtractionCursor cursor = at("10", "x");
    assertThat(cursor.covers("9", "new")).isTrue();
    assertThat(cursor.covers("10", "x")).isTrue();
    assertThat(cursor.covers("10", "new")).isFalse();
    assertThat(cursor.covers("11", "x")).isFalse();
    assertThat(cursor.covers(null, "x")).isFalse();
    assertThat(ExtractionCursor.BEGINNING.covers("1", "x")).isFalse();
  }

  @Test
  void movesForwardOnly() {
    ExtractionCursor cursor =
        ExtractionCursor.BEGINNING
            .after("10", "a")
            .after("9", "b")
            .after("10", "c")
            .after(null, "");
    assertThat(cursor).isEqualTo(at("10", "a", "c"));
    assertThat(cursor.after("11", "d")).isEqualTo(at("11", "d"));
    assertThat(cursor.merge(ExtractionCursor.BEGINNING)).isEqualTo(cursor);
    assertThat(ExtractionCursor.BEGINNING.merge(cursor)).isEqualTo(cursor);
  }

  @Test
  void keepsTheListOfSeenRecordsShort() {
    ExtractionCursor cursor = ExtractionCursor.BEGINNING;
    for (int i = 0; i < 200; i++) {
      cursor = cursor.after("10", "f" + i);
    }
    assertThat(cursor.seen()).hasSize(150);
  }
}
