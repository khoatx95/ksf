package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.domain.exception.InvalidCursorException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;

/** A place in a list that shows the newest entry first. */
record Position(Instant at, UUID id) {

  static final Position LATEST =
      new Position(Instant.parse("9999-01-01T00:00:00Z"), new UUID(-1, -1));

  static Position parse(String text) {
    int split = text.indexOf('_');
    try {
      return new Position(
          Instant.parse(text.substring(0, Math.max(split, 0))),
          UUID.fromString(text.substring(split + 1)));
    } catch (DateTimeParseException | IllegalArgumentException e) {
      throw new InvalidCursorException(e);
    }
  }

  @Override
  public String toString() {
    return at + "_" + id;
  }
}
