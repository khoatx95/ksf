package com.kbi.factory.adapter.in.web.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** An authenticator's signature over a challenge, in base64url. */
public record AssertionRequest(
    @NotNull @Size(min = 1, max = 1400) @Pattern(regexp = "[A-Za-z0-9_-]+") String credentialId,
    @NotNull @Size(min = 1, max = 8192) @Pattern(regexp = "[A-Za-z0-9_-]+") String clientDataJson,
    @NotNull @Size(min = 1, max = 8192) @Pattern(regexp = "[A-Za-z0-9_-]+")
        String authenticatorData,
    @NotNull @Size(min = 1, max = 1400) @Pattern(regexp = "[A-Za-z0-9_-]+") String signature) {}
