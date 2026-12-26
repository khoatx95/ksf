package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.DatasetName;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * An event that was set aside.
 *
 * @param offset its place in the dead-letter topic
 * @param failedAt when it was set aside
 * @param sourcePartition where it is in the raw topic
 * @param body its text; absent when the bytes are no UTF-8
 */
public record DeadLetter(
    DatasetName dataset,
    long offset,
    Instant failedAt,
    String code,
    String message,
    int sourcePartition,
    long sourceOffset,
    String schemaVersion,
    @Nullable String source,
    @Nullable String eventId,
    @Nullable String body) {}
