package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** One dead letter, without its event. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DeadLetterResponse(
    long offset,
    Instant failedAt,
    String code,
    String message,
    @Nullable String source,
    @Nullable String eventId,
    int sourcePartition,
    long sourceOffset,
    String schemaVersion,
    @Nullable Instant replayedAt,
    @Nullable String replayedBy) {}
