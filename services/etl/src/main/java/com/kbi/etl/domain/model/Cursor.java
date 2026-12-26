package com.kbi.etl.domain.model;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** How far a job has read its source; moved only when the output before it is durable (FR-005). */
public record Cursor(JobName job, @Nullable String position, Instant changedAt, String changedBy) {}
