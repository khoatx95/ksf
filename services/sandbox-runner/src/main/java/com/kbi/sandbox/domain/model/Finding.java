package com.kbi.sandbox.domain.model;

/**
 * One thing a scan found: where, and by which rule. It never holds the text that was found.
 *
 * @param path from the root of the project
 */
public record Finding(
    FindingKind kind, String rule, Severity severity, String path, int line, String message) {

  private static final int LONGEST_RULE = 200;
  private static final int LONGEST_PATH = 300;
  private static final int LONGEST_MESSAGE = 500;

  /** Keeps what it says within bounds, so a report stays of a bounded size. */
  public Finding {
    rule = shortened(rule, LONGEST_RULE);
    path = shortened(path, LONGEST_PATH);
    message = shortened(message, LONGEST_MESSAGE);
    line = Math.max(line, 0);
  }

  private static String shortened(String text, int most) {
    return text.length() <= most ? text : text.substring(0, most);
  }
}
