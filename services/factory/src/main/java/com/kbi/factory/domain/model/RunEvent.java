package com.kbi.factory.domain.model;

/** What can happen to a run. */
public enum RunEvent {
  START,
  CLAIM,
  CLAIM_EXPIRED,
  SUBMIT,
  NEEDS_AGENT,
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
  COMPLETE
}
