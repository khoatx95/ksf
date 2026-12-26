package com.kbi.etl.domain.model;

/** The changes that the audit trail records. */
public enum AuditAction {
  SOURCE_REGISTERED,
  SOURCE_CHANGED,
  SOURCE_DISABLED,
  SOURCE_ENABLED
}
