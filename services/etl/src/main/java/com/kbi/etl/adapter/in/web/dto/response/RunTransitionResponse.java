package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kbi.etl.domain.model.RunEvent;
import com.kbi.etl.domain.model.RunState;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** One entry of a run's history. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RunTransitionResponse(
    RunState from, RunEvent event, RunState to, String actor, @Nullable String note, Instant at) {}
