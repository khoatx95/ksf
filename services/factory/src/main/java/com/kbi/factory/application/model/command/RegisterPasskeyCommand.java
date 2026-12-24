package com.kbi.factory.application.model.command;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A new passkey of the caller. {@code authenticatedAt} is when they last signed in. */
public record RegisterPasskeyCommand(
    UUID challengeId,
    String name,
    PasskeyRegistrationResponse response,
    @Nullable Instant authenticatedAt) {}
