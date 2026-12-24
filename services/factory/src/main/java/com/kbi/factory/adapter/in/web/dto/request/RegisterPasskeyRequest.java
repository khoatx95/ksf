package com.kbi.factory.adapter.in.web.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** A new passkey: the authenticator's answer to the challenge, in base64url. */
public record RegisterPasskeyRequest(
    @NotNull UUID challengeId,
    @NotBlank @Size(max = 100) String name,
    @NotNull @Size(min = 1, max = 1400) @Pattern(regexp = "[A-Za-z0-9_-]+") String credentialId,
    @NotNull @Size(min = 1, max = 8192) @Pattern(regexp = "[A-Za-z0-9_-]+") String clientDataJson,
    @NotNull @Size(min = 1, max = 32768) @Pattern(regexp = "[A-Za-z0-9_-]+")
        String attestationObject) {}
