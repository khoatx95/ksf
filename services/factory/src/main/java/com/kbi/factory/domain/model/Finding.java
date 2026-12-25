package com.kbi.factory.domain.model;

/** One finding of a scanner: what, how serious, and where in the project. */
public record Finding(
    FindingKind kind, String rule, Severity severity, String path, int line, String message) {

  /** Every secret blocks, and a security finding of High or Critical severity (FR-002). */
  public boolean blocks() {
    return kind == FindingKind.SECRET || severity == Severity.CRITICAL || severity == Severity.HIGH;
  }
}
