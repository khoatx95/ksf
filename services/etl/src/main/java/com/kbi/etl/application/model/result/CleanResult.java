package com.kbi.etl.application.model.result;

/** What becomes of a raw event. */
public sealed interface CleanResult {

  /** It goes to the clean topic. */
  record Cleaned(String event, String schemaVersion) implements CleanResult {}

  /** It was there before and goes nowhere. */
  record Repeated() implements CleanResult {}

  /** It goes to the dead letters. */
  record Refused(String code, String message, String schemaVersion) implements CleanResult {}
}
