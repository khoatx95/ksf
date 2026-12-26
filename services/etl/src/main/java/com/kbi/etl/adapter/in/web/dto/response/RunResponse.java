package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.RunTrigger;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One run. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RunResponse(
    UUID id,
    String job,
    int definitionVersion,
    RunTrigger trigger,
    @Nullable LocalDate from,
    @Nullable LocalDate to,
    RunState state,
    int committedSteps,
    int failedAttempts,
    @Nullable String failure,
    @Nullable Instant scheduledFor,
    Instant createdAt,
    @Nullable Instant startedAt,
    @Nullable Instant finishedAt) {}
