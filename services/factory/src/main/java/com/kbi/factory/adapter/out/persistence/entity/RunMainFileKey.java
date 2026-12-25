package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** One file of one time a run took {@code main}. */
@Embeddable
public record RunMainFileKey(UUID runId, int mainNumber, String filePath) implements Serializable {}
