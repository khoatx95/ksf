package com.kbi.etl.application.model.command;

import org.jspecify.annotations.Nullable;

/**
 * A dead letter to replay.
 *
 * @param event the corrected event; absent to replay the event as it was
 */
public record ReplayCommand(long offset, @Nullable String event) {}
