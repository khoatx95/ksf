package com.kbi.etl.adapter.in.web.dto.response;

import java.time.Instant;

/** One version of a source. */
public record SourceResponse(
    String name,
    int version,
    SourceDefinitionResponse definition,
    Instant changedAt,
    String changedBy) {}
