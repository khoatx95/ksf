package com.kbi.etl.application.port.out;

import java.time.Instant;
import java.util.Optional;

/** Understands cron expressions. */
public interface ScheduleCalendar {

  /** Whether the text is a five-field cron expression. */
  boolean isValid(String expression);

  /** The first time after the given one, in UTC; empty when there is none. */
  Optional<Instant> next(String expression, Instant after);
}
