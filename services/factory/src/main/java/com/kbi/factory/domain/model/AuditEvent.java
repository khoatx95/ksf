package com.kbi.factory.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Who changed what, when and in which request (PRD-001 FR-005). Events are never changed. */
public record AuditEvent(
    UUID id,
    String actor,
    ProjectId projectId,
    AuditAction action,
    String target,
    Instant occurredAt,
    String traceId) {}
