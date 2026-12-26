package com.kbi.etl.application.model.result;

import org.jspecify.annotations.Nullable;

/** A table with what its reviewed file says; null when no file describes it any more. */
public record TableDetails(
    TableSnapshot snapshot, @Nullable String owner, @Nullable String description) {}
