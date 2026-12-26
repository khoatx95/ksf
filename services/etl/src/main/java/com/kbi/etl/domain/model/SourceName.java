package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidSourceException;
import java.util.regex.Pattern;

/** The unique name of a source, such as {@code github-issues}; part of topics and lake paths. */
public record SourceName(String value) {

  static final Pattern SHAPE = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");
  static final int MAX_LENGTH = 63;

  /** Refuses a name that a topic or a path could not carry. */
  public SourceName {
    if (!isValid(value)) {
      throw new InvalidSourceException("A source name is lowercase words joined by hyphens");
    }
  }

  /** Whether the text could be the name of a source. */
  public static boolean isValid(String value) {
    return value.length() <= MAX_LENGTH && SHAPE.matcher(value).matches();
  }
}
