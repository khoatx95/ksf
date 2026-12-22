package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** One history entry of one run. */
@Embeddable
public record RunTransitionKey(UUID runId, long transitionNumber) implements Serializable {}
