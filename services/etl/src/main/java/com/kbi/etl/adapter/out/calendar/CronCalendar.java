package com.kbi.etl.adapter.out.calendar;

import com.kbi.etl.application.port.out.ScheduleCalendar;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Optional;
import org.springframework.scheduling.support.CronExpression;

/** Reads cron expressions of five fields, in UTC, with Spring's parser. */
public final class CronCalendar implements ScheduleCalendar {

  private static final String AT_SECOND_ZERO = "0 ";
  private static final int FIELDS = 5;

  @Override
  public boolean isValid(String expression) {
    return expression.strip().split("\\s+", -1).length == FIELDS
        && CronExpression.isValidExpression(AT_SECOND_ZERO + expression);
  }

  @Override
  public Optional<Instant> next(String expression, Instant after) {
    ZonedDateTime next =
        CronExpression.parse(AT_SECOND_ZERO + expression).next(after.atZone(ZoneOffset.UTC));
    return Optional.ofNullable(next).map(ZonedDateTime::toInstant);
  }
}
