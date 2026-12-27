package com.kbi.etl.adapter.in.web.dto.response;

import java.time.Instant;

/** What the recipient of a share read of a dataset in one minute. */
public record DataAccessResponse(
    String dataset, Instant accessedAt, long requestCount, long recordCount) {}
