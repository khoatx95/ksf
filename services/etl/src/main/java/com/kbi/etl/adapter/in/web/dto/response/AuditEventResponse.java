package com.kbi.etl.adapter.in.web.dto.response;

import com.kbi.etl.domain.model.AuditAction;
import java.time.Instant;
import java.util.UUID;

/** One entry of the audit trail. */
public record AuditEventResponse(
    UUID id, String actor, AuditAction action, String target, Instant occurredAt, String traceId) {}
