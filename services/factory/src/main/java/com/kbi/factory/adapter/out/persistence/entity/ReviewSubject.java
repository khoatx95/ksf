package com.kbi.factory.adapter.out.persistence.entity;

import java.util.UUID;

/** What a review is about. */
public record ReviewSubject(
    UUID projectId, UUID runId, int versionNumber, String treeSha256, boolean blocking) {}
