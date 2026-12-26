package com.kbi.etl.application.service.lakehouse;

import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.LakeDataset;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * The columns that each input of a dataset has, as its table with received records notes them
 * (PRD-021 FR-007).
 */
final class InputColumns {

  private static final String PREFIX = "columns/";

  private InputColumns() {}

  /**
   * The properties after the input has these columns; the same ones when nothing changed.
   *
   * @throws StepFailedException when a column is missing or has another type, which stops the
   *     dataset until somebody decides
   */
  static Map<String, String> accept(
      Map<String, String> properties, String input, List<LakeColumn> columns, LakeDataset dataset) {
    Map<String, ColumnType> now = new LinkedHashMap<>();
    for (LakeColumn column : columns) {
      if (column.name().startsWith("_")) {
        throw new StepFailedException(
            "The column " + column.name() + " of " + input + " begins with an underscore", null);
      }
      now.put(column.name(), dataset.types().getOrDefault(column.name(), column.type()));
    }
    for (LakeColumn known : read(properties.getOrDefault(PREFIX + input, ""))) {
      check(input, known, now.get(known.name()), dataset);
    }
    Map<String, String> next = new HashMap<>(properties);
    next.put(
        PREFIX + input,
        now.entrySet().stream()
            .map(column -> column.getKey() + " " + column.getValue().name())
            .collect(Collectors.joining(";")));
    return next;
  }

  private static void check(
      String input, LakeColumn known, @Nullable ColumnType type, LakeDataset dataset) {
    ColumnType wanted = dataset.types().getOrDefault(known.name(), known.type());
    if (type == null && !dataset.retired().contains(known.name())) {
      throw new StepFailedException(
          "The column " + known.name() + " of " + input + " was removed", null);
    }
    if (type != null && !type.equals(wanted)) {
      throw new StepFailedException(
          "The column %s of %s was %s and is %s now"
              .formatted(known.name(), input, wanted.name(), type.name()),
          null);
    }
  }

  private static List<LakeColumn> read(String columns) {
    return Arrays.stream(columns.split(";"))
        .filter(column -> !column.isEmpty())
        .map(column -> column.split(" ", 2))
        .map(column -> new LakeColumn(column[0], new ColumnType(column[1])))
        .toList();
  }

  /** The columns of all inputs together. */
  static List<LakeColumn> all(Map<String, String> properties) {
    Map<String, LakeColumn> all = new LinkedHashMap<>();
    properties.entrySet().stream()
        .filter(property -> property.getKey().startsWith(PREFIX))
        .sorted(Map.Entry.comparingByKey())
        .flatMap(property -> read(property.getValue()).stream())
        .forEach(column -> {
          // Engines do not tell capitals from small letters in names.
          LakeColumn other = all.putIfAbsent(column.name().toLowerCase(Locale.ROOT), column);
          if (other != null && !other.equals(column)) {
            throw new StepFailedException(
                "The inputs do not agree about the column " + column.name(), null);
          }
        });
    return List.copyOf(all.values());
  }
}
