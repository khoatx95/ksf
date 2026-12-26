package com.kbi.etl.application.model.result;

import org.jspecify.annotations.Nullable;

/** The two fields of an event that the ingestion reads; either may be absent. */
public record EventFields(@Nullable String key, @Nullable String id) {}
