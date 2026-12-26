package com.kbi.etl.domain.model;

/** Why a run exists. */
public enum RunTrigger {
  SCHEDULE,
  DEPENDENCY,
  OPERATOR,
  /** Reads a range of dates again; it never moves the cursor. */
  BACKFILL
}
