package com.kbi.factory.domain.model;

import java.util.regex.Pattern;

/**
 * The name of a project, unique across the factory: 1 to 100 letters, digits, spaces, dots,
 * underscores or hyphens, starting with a letter or digit and not ending with a space.
 */
public record ProjectName(String value) {

  /** The accepted form, shared with request validation. */
  public static final String PATTERN =
      "^[\\p{L}\\p{N}]([\\p{L}\\p{N} ._-]{0,98}[\\p{L}\\p{N}._-])?$";

  private static final Pattern COMPILED = Pattern.compile(PATTERN);

  /** Refuses a name outside the accepted form. */
  public ProjectName {
    if (!COMPILED.matcher(value).matches()) {
      throw new IllegalArgumentException("Invalid project name");
    }
  }
}
