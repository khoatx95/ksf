package com.kbi.etl.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/** Orders the values with which records tell when they changed. */
public final class ChangeMarkers {

  private ChangeMarkers() {}

  /** Compares numbers as numbers, points in time as such, and anything else as text. */
  public static int compare(String left, String right) {
    Optional<BigDecimal> leftNumber = number(left);
    Optional<BigDecimal> rightNumber = number(right);
    if (leftNumber.isPresent() && rightNumber.isPresent()) {
      return leftNumber.get().compareTo(rightNumber.get());
    }
    Optional<Instant> leftTime = time(left);
    Optional<Instant> rightTime = time(right);
    if (leftTime.isPresent() && rightTime.isPresent()) {
      return leftTime.get().compareTo(rightTime.get());
    }
    return left.compareTo(right);
  }

  /** The point in time that the marker names. */
  public static Optional<Instant> time(String marker) {
    try {
      return Optional.of(OffsetDateTime.parse(marker).toInstant());
    } catch (DateTimeParseException e) {
      return Optional.empty();
    }
  }

  private static Optional<BigDecimal> number(String marker) {
    try {
      return Optional.of(new BigDecimal(marker));
    } catch (NumberFormatException e) {
      return Optional.empty();
    }
  }
}
