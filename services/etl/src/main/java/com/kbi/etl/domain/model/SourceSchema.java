package com.kbi.etl.domain.model;

import java.time.Instant;

/** One version of the JSON Schema that the records of a source must meet. */
public record SourceSchema(
    SourceName source, int version, String document, Instant changedAt, String changedBy) {}
