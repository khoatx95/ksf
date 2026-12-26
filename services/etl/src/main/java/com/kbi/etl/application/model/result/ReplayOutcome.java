package com.kbi.etl.application.model.result;

/** What became of the request to replay a dead letter. */
public record ReplayOutcome(long offset, Status status) {

  /** The possible outcomes. */
  public enum Status {
    REPLAYED,
    ALREADY_REPLAYED,
    NOT_FOUND,
    NOT_REPLAYABLE
  }
}
