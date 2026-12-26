package com.kbi.etl.application.model.result;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** What a clean event says about itself, as CloudEvents 1.0 defines it. */
public record CloudEvent(
    String id, String source, String type, @Nullable String subject, Instant time) {}
