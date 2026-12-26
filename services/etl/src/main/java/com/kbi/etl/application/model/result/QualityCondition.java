package com.kbi.etl.application.model.result;

/** What can be wrong with data so that its owner has to act. */
public enum QualityCondition {
  /** A quality rule is not met; 1 or 0. */
  RULES_FAILED,
  /** The last run of a job failed; 1 or 0. */
  JOBS_FAILED,
  /** So many events wait for a consumer for too long. */
  EVENTS_OVERDUE,
  /** So many events could not be processed lately. */
  DEAD_LETTERS,
  /** The last run of a source has no manifest; 1 or 0. */
  MANIFESTS_MISSING
}
