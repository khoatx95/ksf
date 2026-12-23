package com.kbi.factory.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** One entry of a run's history. */
public record RunTransitionResponse(
    long number,
    String from,
    String event,
    String to,
    String actor,
    Instant occurredAt,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String note) {}
