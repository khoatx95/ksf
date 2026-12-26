package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidRequestException;
import java.time.LocalDate;

/** The days of a backfill, both included. */
public record DateRange(LocalDate from, LocalDate to) {

  private static final int MAX_DAYS = 3660;

  /** Refuses a range that ends before it starts or is longer than ten years. */
  public DateRange {
    if (to.isBefore(from) || from.plusDays(MAX_DAYS).isBefore(to)) {
      throw new InvalidRequestException(
          "INVALID_RANGE", "A backfill covers one day to ten years, in order");
    }
  }
}
