package com.kbi.factory.adapter.in.web.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/** The body that approves the content with this digest. */
public record ApprovalRequest(
    @NotNull @Pattern(regexp = "[0-9a-f]{64}") String digest,
    @NotNull UUID challengeId,
    @NotNull @Valid AssertionRequest assertion) {}
