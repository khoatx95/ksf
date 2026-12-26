package com.kbi.etl.adapter.in.web.dto.response;

import java.time.Instant;
import tools.jackson.databind.JsonNode;

/** One version of the schema of a source. */
public record SchemaResponse(int version, JsonNode schema, Instant changedAt, String changedBy) {}
