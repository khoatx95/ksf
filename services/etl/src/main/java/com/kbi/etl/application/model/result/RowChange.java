package com.kbi.etl.application.model.result;

import java.time.Instant;

/**
 * A change of a row of a captured table.
 *
 * @param operation INSERT, UPDATE, DELETE or SNAPSHOT
 * @param changedAt when the database committed it
 */
public record RowChange(String operation, Instant changedAt) {}
