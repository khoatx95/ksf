package com.kbi.factory.domain.model;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/** The states of a run; {@link #on} is the whole state machine of PRD-003 and PRD-011. */
public enum RunState {
  CREATED,
  WAITING_FOR_AGENT,
  AGENT_WORKING,
  FACTORY_RUNNING,
  WAITING_FOR_APPROVAL,
  PAUSED,
  /** The pull request is open; a person decides what becomes of it. */
  WAITING_FOR_MERGE,
  COMPLETED,
  STOPPED;

  /** Whether the run is finished and no event changes it. */
  public boolean isTerminal() {
    return this == COMPLETED || this == STOPPED;
  }

  /** The state the event leads to; empty when the machine declares no such transition. */
  public Optional<RunState> on(RunEvent event) {
    return Optional.ofNullable(transitions().get(event));
  }

  private Map<RunEvent, RunState> transitions() {
    return TRANSITIONS.getOrDefault(this, Map.of());
  }

  /** Each unfinished run's transitions; a finished run has none. */
  private static final Map<RunState, Map<RunEvent, RunState>> TRANSITIONS =
      Map.of(
          CREATED,
          Map.of(RunEvent.START, WAITING_FOR_AGENT, RunEvent.STOP, STOPPED),
          WAITING_FOR_AGENT,
          open(
              Map.of(
                  RunEvent.CLAIM, AGENT_WORKING,
                  RunEvent.ALARMS_CLEARED, WAITING_FOR_APPROVAL,
                  RunEvent.MAIN_CHANGED, PAUSED)),
          AGENT_WORKING,
          open(
              Map.of(
                  RunEvent.CLAIM_EXPIRED, WAITING_FOR_AGENT,
                  RunEvent.SUBMIT, FACTORY_RUNNING,
                  RunEvent.PROBLEM_REPORTED, PAUSED)),
          FACTORY_RUNNING,
          open(
              Map.of(
                  RunEvent.NEEDS_AGENT, WAITING_FOR_AGENT,
                  RunEvent.NEEDS_APPROVAL, WAITING_FOR_APPROVAL,
                  RunEvent.PUBLISH_CONFLICT, WAITING_FOR_AGENT,
                  RunEvent.PUBLISH_BLOCKED, PAUSED,
                  RunEvent.LIMIT_REACHED, PAUSED,
                  RunEvent.AWAIT_MERGE, WAITING_FOR_MERGE,
                  RunEvent.MAIN_CHANGED, PAUSED,
                  RunEvent.COMPLETE, COMPLETED)),
          WAITING_FOR_APPROVAL,
          open(
              Map.of(
                  RunEvent.APPROVE, FACTORY_RUNNING,
                  RunEvent.REJECT, WAITING_FOR_AGENT,
                  RunEvent.DESIGN_WRONG, PAUSED)),
          PAUSED,
          open(
              Map.of(
                  RunEvent.RESUME, WAITING_FOR_AGENT,
                  RunEvent.RETRY, FACTORY_RUNNING,
                  RunEvent.ALARMS_CLEARED, WAITING_FOR_APPROVAL,
                  RunEvent.REDO_DESIGN, WAITING_FOR_AGENT)),
          WAITING_FOR_MERGE,
          open(Map.of(RunEvent.CHECKS_FAILED, WAITING_FOR_AGENT)));

  /**
   * The transitions of an unfinished run: its own, and those that end it at any point, a stop by a
   * person and the end of its pull request.
   */
  private static Map<RunEvent, RunState> open(Map<RunEvent, RunState> own) {
    Map<RunEvent, RunState> all = new EnumMap<>(own);
    all.put(RunEvent.STOP, STOPPED);
    all.put(RunEvent.MERGED, COMPLETED);
    all.put(RunEvent.CLOSED, STOPPED);
    return all;
  }
}
