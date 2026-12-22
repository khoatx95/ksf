package com.kbi.factory.adapter.in.web.dto.response;

import java.time.Instant;

/** One stored input version, without its content. */
public record InputVersionResponse(
    int version, String author, Instant submittedAt, String sha256, long sizeBytes) {}
