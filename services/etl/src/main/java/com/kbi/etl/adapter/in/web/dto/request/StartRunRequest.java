package com.kbi.etl.adapter.in.web.dto.request;

import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;

/** What to run: the job as usual, or the days of a backfill. */
public record StartRunRequest(@Nullable @Valid BackfillRequest backfill) {}
