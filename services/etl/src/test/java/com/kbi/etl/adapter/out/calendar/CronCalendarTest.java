package com.kbi.etl.adapter.out.calendar;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Five-field cron expressions in UTC. */
class CronCalendarTest {

  private final CronCalendar calendar = new CronCalendar();

  @Test
  void readsFiveFieldsOnly() {
    assertThat(calendar.isValid("*/5 * * * *")).isTrue();
    for (String wrong : List.of("", "* * * *", "0 * * * * *", "61 * * * *", "hourly")) {
      assertThat(calendar.isValid(wrong)).as(wrong).isFalse();
    }
  }

  @Test
  void findsTheNextTimeInUtc() {
    Instant after = Instant.parse("2026-12-26T10:59:30Z");
    assertThat(calendar.next("0 * * * *", after)).contains(Instant.parse("2026-12-26T11:00:00Z"));
    assertThat(calendar.next("0 0 31 2 *", after)).isEmpty();
  }
}
