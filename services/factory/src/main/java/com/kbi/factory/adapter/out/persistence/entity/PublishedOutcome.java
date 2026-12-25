package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import org.jspecify.annotations.Nullable;

/** How publishing ended so far. */
@Embeddable
public record PublishedOutcome(
    String publicationState,
    @Nullable Integer pullNumber,
    @Nullable String pullUrl,
    @Nullable String problem) {}
