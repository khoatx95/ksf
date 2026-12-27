package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A share as the API shows it. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ShareResponse(
    String name,
    String recipient,
    List<String> datasets,
    String purpose,
    String owner,
    LocalDate startsOn,
    LocalDate endsOn,
    boolean isActive,
    @Nullable Instant revokedAt) {}
