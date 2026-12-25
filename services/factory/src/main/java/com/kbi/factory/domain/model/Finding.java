package com.kbi.factory.domain.model;

/**
 * One finding of a scanner: what, how serious, and where in the project.
 *
 * @param id of the finding in its run, which stays while the line it names stays the same; empty
 *     until the factory gives it one
 */
public record Finding(
    FindingKind kind,
    String rule,
    Severity severity,
    String path,
    int line,
    String message,
    String id) {

  /** A finding as a scanner reports it. */
  public Finding(
      FindingKind kind, String rule, Severity severity, String path, int line, String message) {
    this(kind, rule, severity, path, line, message, "");
  }

  /** Every secret blocks, and a security finding of High or Critical severity (FR-002). */
  public boolean blocks() {
    return kind == FindingKind.SECRET || severity == Severity.CRITICAL || severity == Severity.HIGH;
  }

  /** This finding under its id. */
  public Finding identified(String assigned) {
    return new Finding(kind, rule, severity, path, line, message, assigned);
  }
}
