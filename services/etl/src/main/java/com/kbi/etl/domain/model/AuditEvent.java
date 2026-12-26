package com.kbi.etl.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Who changed what, when and in which request (PRD-015 FR-007). Events are never changed. */
public record AuditEvent(
    UUID id, String actor, AuditAction action, String target, Instant occurredAt, String traceId) {}
