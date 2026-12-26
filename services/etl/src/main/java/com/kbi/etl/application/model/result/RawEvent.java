package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.SourceName;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * An event as it was received.
 *
 * @param key the value that orders it; absent when the event has none
 * @param body the text of the event, unchanged
 * @param id the ID that its sender gave it
 */
public record RawEvent(
    DatasetName dataset,
    SourceName source,
    @Nullable String key,
    @Nullable String id,
    String body,
    Instant receivedAt,
    String traceId) {}
