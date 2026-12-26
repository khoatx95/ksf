package com.kbi.etl.domain.model;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** One entry of a run's history. */
public record RunTransition(
    RunState from, RunEvent event, RunState to, String actor, @Nullable String note, Instant at) {}
