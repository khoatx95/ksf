package com.kbi.factory.application.model.result;

/** What a merge or CI result did to its run (PRD-013). */
public enum ResultEffect {
  /** The run is complete: its pull request was merged. */
  COMPLETED,
  /** The run is stopped: its pull request was closed. */
  STOPPED,
  /** The first failure of a check: it is to run once more. */
  RERUN_WANTED,
  /** The second failure of a check: the run went back to the agent. */
  RETURNED,
  /** Nothing changed, for example because the result was known already. */
  NONE
}
