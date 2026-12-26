package com.kbi.etl.adapter.in.web.dto.response;

import java.time.Instant;

/** A version of a table and what made it. */
public record TableVersionResponse(long version, Instant changedAt, String operation) {}
