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
  PROBLEM_REPORTED,
  DESIGN_WRONG,
  STOP,
  COMPLETE
}
