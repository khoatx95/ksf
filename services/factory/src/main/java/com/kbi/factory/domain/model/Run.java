package com.kbi.factory.domain.model;

import com.kbi.factory.domain.exception.InvalidRunTransitionException;
import java.time.Instant;

/**
 * One pass of the pipeline for one input version. Its state changes only through {@link #on}; the
 * version counts those changes and detects concurrent ones.
 */
public record Run(
    RunId id,
    ProjectId projectId,
    int number,
    int inputVersion,
    RunState state,
    String startedBy,
    Instant createdAt,
    Instant updatedAt,
    long version) {

  /** A run that has not started yet; it has no number until it is stored. */
  public static Run created(
      RunId id, ProjectId projectId, int inputVersion, String startedBy, Instant at) {
    return new Run(id, projectId, 0, inputVersion, RunState.CREATED, startedBy, at, at, 0);
  }

  /** The run after the event, or a refusal when the state machine has no such transition. */
  public Run on(RunEvent event, Instant at) {
    RunState next = state.on(event).orElseThrow(InvalidRunTransitionException::new);
    return new Run(
        id, projectId, number, inputVersion, next, startedBy, createdAt, at, version + 1);
  }

  /** This run with the number it got when it was stored. */
  public Run numbered(int assigned) {
    return new Run(
        id, projectId, assigned, inputVersion, state, startedBy, createdAt, updatedAt, version);
  }
}
