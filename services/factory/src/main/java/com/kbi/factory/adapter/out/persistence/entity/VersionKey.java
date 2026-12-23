package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** One spec or design version of one project. */
@Embeddable
public record VersionKey(UUID projectId, int versionNumber) implements Serializable {}
