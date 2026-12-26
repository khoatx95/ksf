package com.kbi.etl.application.model.command;

import com.kbi.etl.domain.model.DatasetName;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * An event as it lies in its raw topic.
 *
 * @param body its text; absent when the bytes are no UTF-8
 * @param receivedAt when the ingestion took it
 */
public record ReceivedEvent(
    DatasetName dataset,
    int partition,
    long offset,
    @Nullable String key,
    @Nullable String body,
    @Nullable String source,
    @Nullable String id,
    Instant receivedAt) {}
