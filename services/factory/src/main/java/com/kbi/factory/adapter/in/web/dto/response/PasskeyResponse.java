package com.kbi.factory.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One passkey of the caller. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PasskeyResponse(
    UUID id, String name, Instant createdAt, @Nullable Instant lastUsedAt) {}
