package com.kbi.factory.adapter.in.web.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Which decision on which content is about to be confirmed. */
public record DecisionChallengeRequest(
    @NotNull @Pattern(regexp = "APPROVE|REJECT") String decision,
    @NotNull @Pattern(regexp = "[0-9a-f]{64}") String digest) {}
