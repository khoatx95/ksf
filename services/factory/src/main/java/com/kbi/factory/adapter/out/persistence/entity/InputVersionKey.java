package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** One version of one project's input. */
@Embeddable
public record InputVersionKey(UUID projectId, int versionNumber) implements Serializable {}
