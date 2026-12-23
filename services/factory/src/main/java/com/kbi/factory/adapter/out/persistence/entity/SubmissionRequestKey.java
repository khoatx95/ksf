package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** One request ID of one project. */
@Embeddable
public record SubmissionRequestKey(UUID projectId, UUID requestId) implements Serializable {}
