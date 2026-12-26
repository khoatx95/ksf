package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** How a dataset did by one of its rules. */
public record QualityResultResponse(
    String dataset,
    String rule,
    String severity,
    boolean isMet,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Long measured,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Instant latestRecordAt,
    long limit,
    Instant checkedAt) {}
