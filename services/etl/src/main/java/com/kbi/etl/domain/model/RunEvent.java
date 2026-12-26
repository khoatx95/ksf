package com.kbi.etl.domain.model;

/** What moves a run from one state to another. */
public enum RunEvent {
  START,
  WORKER_LOST,
  COMPLETE,
  ATTEMPTS_EXHAUSTED,
  STOP,
  RESTART,
  ABANDON
}
