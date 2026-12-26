package com.kbi.etl.application.model.result;

import java.time.Instant;

/** A change that made a version of a table. */
public record TableVersion(long version, Instant changedAt, String operation) {}
