package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidSourceException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Reads typed values out of a source's options and names the option that is wrong. */
final class SourceOptions {

  private SourceOptions() {}

  /** One of the constants, written in lowercase. */
  static <E extends Enum<E>> E choice(
      SourceDefinition source, String option, Class<E> type, E fallback) {
    String text = source.option(option).orElse(null);
    if (text == null) {
      return fallback;
    }
    for (E value : type.getEnumConstants()) {
      if (value.name().toLowerCase(Locale.ROOT).equals(text)) {
        return value;
      }
    }
    throw new InvalidSourceException("The option " + option + " has no such value");
  }

  /** A whole number from 1. */
  static int number(SourceDefinition source, String option, int fallback, int max) {
    String text = source.option(option).orElse(null);
    if (text == null) {
      return fallback;
    }
    if (text.matches("[1-9][0-9]{0,8}") && Integer.parseInt(text) <= max) {
      return Integer.parseInt(text);
    }
    throw new InvalidSourceException("The option " + option + " is a number from 1 to " + max);
  }

  /** One JSON pointer, when the option is set. */
  static Optional<String> pointer(SourceDefinition source, String option) {
    List<String> pointers = pointers(source, option);
    if (pointers.size() > 1) {
      throw new InvalidSourceException("The option " + option + " is one JSON pointer");
    }
    return pointers.stream().findFirst();
  }

  /** A list of JSON pointers. */
  static List<String> pointers(SourceDefinition source, String option) {
    List<String> pointers = source.optionList(option);
    if (pointers.stream().anyMatch(pointer -> !pointer.startsWith("/"))) {
      throw new InvalidSourceException("The option " + option + " holds JSON pointers");
    }
    return pointers;
  }
}
