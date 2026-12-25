package com.kbi.factory.adapter.in.web.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** What the sandbox runner holds, and how many more builds it has room for. */
public record ClaimBuildsRequest(
    @NotNull @Size(max = 8) List<@NotNull UUID> holding,
    @NotNull @Min(0) @Max(8) Integer freeSlots) {}
