package com.kbi.factory.domain.model;

import java.time.Instant;

/** One stored version of a project's input (PRD-002 FR-001). A version is never changed. */
public record InputVersion(
    ProjectId projectId,
    int number,
    String author,
    Instant submittedAt,
    ContentDigest digest,
    long sizeBytes) {}
