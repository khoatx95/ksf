package com.kbi.factory.adapter.in.web.dto.response;

import java.time.Instant;
import java.util.UUID;

/** One run. */
public record RunResponse(
    UUID id,
    int number,
    int inputVersion,
    String state,
    String startedBy,
    Instant createdAt,
    Instant updatedAt) {}
