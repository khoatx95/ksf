package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** How far a job has read its source. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CursorResponse(@Nullable String position, Instant changedAt, String changedBy) {}
