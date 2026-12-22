package com.kbi.factory.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of projects; {@code nextCursor} is absent on the last page. */
public record ProjectPageResponse(
    List<ProjectSummaryResponse> items,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String nextCursor) {}
