package com.kbi.factory.application.model.command;

import org.jspecify.annotations.Nullable;

/**
 * A merge or CI result that a person, or a pipeline with a person's token, records (PRD-013
 * FR-007).
 *
 * @param result what happened
 * @param check the name of the check that failed; null unless a check failed
 * @param attempt what tells this failure from another of the same check; null unless a check failed
 */
public record ResultCommand(Result result, @Nullable String check, @Nullable String attempt) {

  /** What can happen to a published run. */
  public enum Result {
    MERGED,
    CLOSED,
    CHECK_FAILED
  }
}
