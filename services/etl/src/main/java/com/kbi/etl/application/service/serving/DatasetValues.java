package com.kbi.etl.application.service.serving;

import com.kbi.etl.application.model.result.PublishedColumn;
import com.kbi.etl.application.model.result.PublishedDataset;
import com.kbi.etl.domain.exception.InvalidCursorException;
import com.kbi.etl.domain.exception.InvalidRequestException;
import com.kbi.etl.domain.model.ColumnType;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Reads the values that clients send as text, and writes the text of a key. */
final class DatasetValues {

  private static final int MAX_TEXT = 256;

  private DatasetValues() {}

  /** The filters by column. */
  static Map<PublishedColumn, Object> filters(
      PublishedDataset dataset, Map<String, String> filters) {
    Map<PublishedColumn, Object> values = new HashMap<>();
    filters.forEach((field, text) -> {
      PublishedColumn column =
          dataset.columns().stream()
              .filter(known -> known.isFilter() && known.field().equals(field))
              .findFirst()
              .orElseThrow(() ->
                  new InvalidRequestException(
                      "UNKNOWN_FILTER", "The dataset cannot be filtered by " + shown(field)));
      try {
        if (text.length() > MAX_TEXT) {
          throw new IllegalArgumentException("Too long");
        }
        values.put(column, value(column.type(), text));
      } catch (IllegalArgumentException | DateTimeException e) {
        throw new InvalidRequestException(
            "INVALID_FILTER", field + " is not a " + column.type().name(), e);
      }
    });
    return values;
  }

  private static String shown(String field) {
    return field.matches("[A-Za-z0-9_]{1,64}") ? field : "this field";
  }

  private static Object value(ColumnType type, String text) {
    if (text.indexOf(0) >= 0) {
      throw new IllegalArgumentException("With a null character");
    }
    return switch (type.name()) {
      case "STRING" -> text;
      case "BIGINT" -> Long.valueOf(text);
      case "BOOLEAN" -> flag(text);
      case "DATE" -> LocalDate.parse(text);
      case "TIMESTAMP" -> Instant.parse(text);
      default -> throw new IllegalArgumentException("No filter for " + type.name());
    };
  }

  private static Boolean flag(String text) {
    if ("true".equals(text) || "false".equals(text)) {
      return Boolean.valueOf(text);
    }
    throw new IllegalArgumentException("Neither true nor false");
  }

  /** The key of a row as text: the length of each value, a colon and the value. */
  static String key(PublishedDataset dataset, Map<String, @Nullable Object> row) {
    return dataset.key().stream()
        .map(column -> Objects.requireNonNull(row.get(column.field())).toString())
        .map(value -> value.length() + ":" + value)
        .collect(Collectors.joining());
  }

  /** The values of a key that {@link #key} wrote; the cursor comes back from the client. */
  static List<Object> parsed(PublishedDataset dataset, String key) {
    List<Object> values = new ArrayList<>();
    try {
      int start = 0;
      for (PublishedColumn column : dataset.key()) {
        int colon = key.indexOf(':', start);
        int end = Math.addExact(colon + 1, Integer.parseInt(key.substring(start, colon)));
        values.add(value(column.type(), key.substring(colon + 1, end)));
        start = end;
      }
      if (start != key.length()) {
        throw new IllegalArgumentException("More values than the key has");
      }
    } catch (IllegalArgumentException
        | ArithmeticException
        | IndexOutOfBoundsException
        | DateTimeException e) {
      throw new InvalidCursorException(e);
    }
    return values;
  }
}
