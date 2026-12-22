package com.kbi.factory.domain.model;

/** The state changes the factory records. */
public enum AuditAction {
  PROJECT_CREATED,
  PROJECT_SETTINGS_CHANGED,
  PROJECT_MEMBERS_CHANGED,
  INPUT_SUBMITTED,
  ARTIFACT_STORED,
  ARTIFACT_SUPERSEDED,
  ARTIFACT_NAMED_BY_APPROVAL,
  ARTIFACT_CONTENT_DELETED
}
