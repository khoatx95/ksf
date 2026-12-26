package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.ConflictException;
import java.util.Map;

/** The states of a run and the only ways between them (PRD-016 FR-003). */
public enum RunState {
  QUEUED,
  RUNNING,
  COMPLETED,
  FAILED,
  STOPPED;

  private static final Map<RunState, Map<RunEvent, RunState>> TRANSITIONS =
      Map.of(
          QUEUED,
          Map.of(RunEvent.START, RUNNING, RunEvent.STOP, STOPPED),
          RUNNING,
          Map.of(
              RunEvent.WORKER_LOST, QUEUED,
              RunEvent.COMPLETE, COMPLETED,
              RunEvent.ATTEMPTS_EXHAUSTED, FAILED,
              RunEvent.STOP, STOPPED),
          FAILED,
          Map.of(RunEvent.RESTART, QUEUED, RunEvent.ABANDON, STOPPED));

  /** Whether the run waits for a worker or has one. */
  public boolean isLive() {
    return this == QUEUED || this == RUNNING;
  }

  /** The state after the event; refused when the state machine has no such transition. */
  public RunState on(RunEvent event) {
    RunState next = TRANSITIONS.getOrDefault(this, Map.of()).get(event);
    if (next == null) {
      throw new ConflictException(
          "INVALID_TRANSITION", "A run that is " + this + " does not take " + event);
    }
    return next;
  }
}
