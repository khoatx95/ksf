package com.kbi.etl.application.model.result;

import java.time.Instant;

/** An object in a list of the lake. */
public record StoredObject(String key, long bytes, Instant modifiedAt) {}
