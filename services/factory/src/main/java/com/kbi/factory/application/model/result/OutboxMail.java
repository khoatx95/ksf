package com.kbi.factory.application.model.result;

import java.util.UUID;

/** A mail that waits in the outbox, and how often sending it failed. */
public record OutboxMail(UUID id, MailMessage message, int attempts) {}
