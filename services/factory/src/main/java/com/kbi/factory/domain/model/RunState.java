package com.kbi.factory.domain.model;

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
    return switch (this) {
      case CREATED -> Map.of(RunEvent.START, WAITING_FOR_AGENT, RunEvent.STOP, STOPPED);
      case WAITING_FOR_AGENT ->
          Map.of(
              RunEvent.CLAIM, AGENT_WORKING,
              RunEvent.ALARMS_CLEARED, WAITING_FOR_APPROVAL,
              RunEvent.STOP, STOPPED);
      case AGENT_WORKING ->
          Map.of(
              RunEvent.CLAIM_EXPIRED, WAITING_FOR_AGENT,
              RunEvent.SUBMIT, FACTORY_RUNNING,
              RunEvent.PROBLEM_REPORTED, PAUSED,
              RunEvent.STOP, STOPPED);
      case FACTORY_RUNNING ->
          Map.of(
              RunEvent.NEEDS_AGENT, WAITING_FOR_AGENT,
              RunEvent.NEEDS_APPROVAL, WAITING_FOR_APPROVAL,
              RunEvent.PUBLISH_CONFLICT, WAITING_FOR_AGENT,
              RunEvent.PUBLISH_BLOCKED, PAUSED,
              RunEvent.LIMIT_REACHED, PAUSED,
              RunEvent.COMPLETE, COMPLETED,
              RunEvent.STOP, STOPPED);
      case WAITING_FOR_APPROVAL ->
          Map.of(
              RunEvent.APPROVE, FACTORY_RUNNING,
              RunEvent.REJECT, WAITING_FOR_AGENT,
              RunEvent.DESIGN_WRONG, PAUSED,
              RunEvent.STOP, STOPPED);
      case PAUSED ->
          Map.of(
              RunEvent.RESUME, WAITING_FOR_AGENT,
              RunEvent.RETRY, FACTORY_RUNNING,
              RunEvent.ALARMS_CLEARED, WAITING_FOR_APPROVAL,
              RunEvent.REDO_DESIGN, WAITING_FOR_AGENT,
              RunEvent.STOP, STOPPED);
      case COMPLETED, STOPPED -> Map.of();
    };
  }
}
