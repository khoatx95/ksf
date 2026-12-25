package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** One time a run took {@code main}. */
@Embeddable
public record RunMainKey(UUID runId, int mainNumber) implements Serializable {}
