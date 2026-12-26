package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidRequestException;
import java.util.regex.Pattern;

/**
 * Somebody whose data must go (PRD-023 FR-007).
 *
 * @param kind what kind of person, as the datasets name it, such as customer
 * @param identifier what the datasets know the person by
 */
public record Person(String kind, String identifier) {

  private static final Pattern KIND = Pattern.compile("[a-z][a-z0-9-]{0,62}");

  /** Without quotes and backslashes, so that it is the same text in SQL and in JSON. */
  private static final Pattern IDENTIFIER = Pattern.compile("[\\p{L}\\p{N}._@+:/-]{1,200}");

  /** Refuses what no dataset can hold. */
  public Person {
    if (!KIND.matcher(kind).matches()) {
      throw new InvalidRequestException(
          "INVALID_PERSON", "A kind of person is lowercase words joined by hyphens");
    }
    if (!IDENTIFIER.matcher(identifier).matches()) {
      throw new InvalidRequestException(
          "INVALID_PERSON", "An identifier has letters, digits and the marks . _ @ + : / -");
    }
  }

  /** Leaves the identifier out, so that no log has it. */
  @Override
  public String toString() {
    return "Person[kind=" + kind + "]";
  }
}
