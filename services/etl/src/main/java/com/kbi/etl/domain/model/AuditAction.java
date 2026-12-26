package com.kbi.etl.domain.model;

/** The changes that the audit trail records. */
public enum AuditAction {
  SOURCE_REGISTERED,
  SOURCE_CHANGED,
  SOURCE_DISABLED,
  SOURCE_ENABLED,
  SCHEMA_REGISTERED,
  JOB_SAVED,
  RUN_REQUESTED,
  BACKFILL_REQUESTED,
  RUN_STOPPED,
  RUN_RESTARTED,
  RUN_ABANDONED,
  CURSOR_RESET
}
