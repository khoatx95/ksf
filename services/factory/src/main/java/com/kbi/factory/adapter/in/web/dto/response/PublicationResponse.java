package com.kbi.factory.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** What was published for a run (PRD-012). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PublicationResponse(
    String state,
    String repository,
    String branch,
    int codeVersion,
    @Nullable Integer pullRequestNumber,
    @Nullable String pullRequestUrl,
    @Nullable String problem,
    @Nullable String unreviewedCommit,
    Instant updatedAt) {}
