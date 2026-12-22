package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** One step of one run. */
@Embeddable
public record RunStepKey(UUID runId, String stepName) implements Serializable {}
