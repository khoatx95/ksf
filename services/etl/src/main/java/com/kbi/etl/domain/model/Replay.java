package com.kbi.etl.domain.model;

import java.time.Instant;

/**
 * One dead letter that was sent through the processor again.
 *
 * @param offset its place in the dead-letter topic
 * @param failedAt when it was set aside; with the place it names the letter even if the topic was
 *     created anew
 */
public record Replay(
    DatasetName dataset, long offset, Instant failedAt, String replayedBy, Instant replayedAt) {}
