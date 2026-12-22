package com.kbi.factory.application.service.ports;

import java.time.Duration;

/**
 * The limits of the job queue: attempts per step of a run, how long a claim lasts unless renewed,
 * the longest a step may run and the pause before a retry.
 */
public record JobSettings(
    int maxAttempts, Duration lease, Duration maxStepDuration, Duration retryDelay) {}
