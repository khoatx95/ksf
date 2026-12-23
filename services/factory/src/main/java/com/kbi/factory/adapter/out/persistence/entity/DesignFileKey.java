package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** One file of one design version. */
@Embeddable
public record DesignFileKey(UUID projectId, int versionNumber, String filePath)
    implements Serializable {}
