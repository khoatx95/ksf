package com.kbi.factory.adapter.in.web.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** The body that rejects the content with this digest, and why. */
public record RejectionRequest(
    @NotNull @Pattern(regexp = "[0-9a-f]{64}") String digest,
    @NotBlank @Size(max = 4000) String reason,
    @NotNull UUID challengeId,
    @NotNull @Valid AssertionRequest assertion) {}
