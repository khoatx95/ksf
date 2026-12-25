package com.kbi.factory.domain.model;

/** What can happen to a run. */
public enum RunEvent {
  START,
  CLAIM,
  CLAIM_EXPIRED,
  SUBMIT,
  NEEDS_AGENT,
  /** What was approved conflicts with {@code main}, and the agent gets it back (PRD-012). */
  PUBLISH_CONFLICT,
  /** Publishing needs a person, for example because the run's branch was edited by hand. */
  PUBLISH_BLOCKED,
  NEEDS_APPROVAL,
  LIMIT_REACHED,
  APPROVE,
  REJECT,
  RESUME,
  /** Resumes a run with the factory step that stopped (PRD-011 FR-004). */
  RETRY,
  /** The last false alarm that held the code back was cleared (PRD-011 FR-005). */
  ALARMS_CLEARED,
  /** Withdraws the project and returns to the design stage (PRD-011 FR-004). */
  REDO_DESIGN,
  PROBLEM_REPORTED,
  DESIGN_WRONG,
  STOP,
  COMPLETE,
  /** The pull request is open and the run ends with what happens to it (PRD-013). */
  AWAIT_MERGE,
  /** A CI check of the published code failed twice (PRD-013 FR-004). */
  CHECKS_FAILED,
  /** The run's pull request was merged (PRD-013 FR-003). */
  MERGED,
  /** The run's pull request was closed without a merge (PRD-013 FR-003). */
  CLOSED,
  /** The contract or the migrations on {@code main} changed under the run (PRD-014 FR-003). */
  MAIN_CHANGED
}
