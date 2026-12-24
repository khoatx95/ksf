package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** One file of one scaffold. */
@Embeddable
public record ScaffoldFileKey(UUID runId, String filePath) implements Serializable {}
