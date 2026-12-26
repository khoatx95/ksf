package com.kbi.etl.application.model.result;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * A record as it was received, with what is known about it.
 *
 * @param origin the partition of a topic or the part of a run that held it
 * @param position its place there
 * @param operation what happened to the row, for the change of one
 * @param payload the text, unchanged; Base64 when it was no text
 * @param document the record itself, when the payload is not it
 * @param violation why it cannot be used; absent when it can
 */
public record BronzeRecord(
    String origin,
    long position,
    @Nullable String eventId,
    Instant receivedAt,
    @Nullable String operation,
    @Nullable Instant changedAt,
    String payload,
    @Nullable String document,
    @Nullable String violation) {}
