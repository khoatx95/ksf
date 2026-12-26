package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/** What a version of a table was built from: a run of a source, or events up to an offset. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TableInputResponse(
    String kind,
    @Nullable String source,
    @Nullable Long sourceVersion,
    @Nullable String runId,
    @Nullable String topicId,
    @Nullable Integer partition,
    @Nullable Long untilOffset) {}
