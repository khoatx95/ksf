package com.kbi.etl.application.service.ports;

import java.time.Duration;

/**
 * The limits of a worker.
 *
 * @param name tells this worker from every other one
 * @param lease how long a worker may be silent before its run is given to another
 * @param maxStepDuration a step that takes longer loses its lease
 * @param maxAttempts how often a step is tried (PRD-016 NFR-003)
 * @param retryDelay the pause before the second attempt; it doubles before the third
 */
public record WorkerSettings(
    String name, Duration lease, Duration maxStepDuration, int maxAttempts, Duration retryDelay) {}
