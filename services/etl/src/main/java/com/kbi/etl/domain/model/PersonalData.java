package com.kbi.etl.domain.model;

import java.util.List;
import java.util.regex.Pattern;

/**
 * What must not reach the lake (PRD-017 FR-008).
 *
 * @param removed the fields to remove, as JSON pointers; {@code *} stands for every element
 * @param masked the text fields in which mentions and email addresses are masked
 */
public record PersonalData(List<String> removed, List<String> masked) {

  // Each run of characters is read once from its start, so the time grows with the text only.
  private static final Pattern EMAIL =
      Pattern.compile(
          "(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]++"
              + "@[A-Za-z0-9-]{1,63}(?:\\.[A-Za-z0-9-]{1,63}){1,8}");
  private static final Pattern MENTION =
      Pattern.compile(
          "(?<![A-Za-z0-9_/.])@[A-Za-z0-9][A-Za-z0-9-]{0,38}(?:/[A-Za-z0-9_.-]{1,100})?");

  /** Copies the lists. */
  public PersonalData {
    removed = List.copyOf(removed);
    masked = List.copyOf(masked);
  }

  /** The text without email addresses and account mentions. */
  public static String mask(String text) {
    // Addresses first: a mention inside one is part of the address.
    String withoutEmail = EMAIL.matcher(text).replaceAll("[email]");
    return MENTION.matcher(withoutEmail).replaceAll("[mention]");
  }
}
