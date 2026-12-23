package com.kbi.factory.bootstrap.properties;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The limits of runs, which only an operator changes (PRD-003 NFR-002, DEC-019), and the timing of
 * the job queue.
 *
 * @param maxAttempts attempts of each step of a run
 * @param maxActive unfinished runs a project may have
 * @param lease how long a claimed job is held unless renewed; a dead worker's job is free after it
 * @param heartbeatInterval how often a worker renews its leases
 * @param maxStepDuration the longest a step may run before its lease is no longer renewed
 * @param pollInterval how often an idle worker looks for jobs
 * @param retryDelay the pause before a failed job runs again
 * @param worker whether this instance takes jobs
 * @param claimTtl how long an agent's claim lasts after its last call
 * @param claimExpiryInterval how often an instance looks for expired claims
 */
@Validated
@ConfigurationProperties("factory.runs")
public record RunProperties(
    @Min(1) @Max(10) int maxAttempts,
    @Min(1) @Max(100) int maxActive,
    // With the poll interval, a dead worker's job is taken again within 2 minutes (NFR-001).
    @NotNull @DurationMin(seconds = 1) @DurationMax(seconds = 110) Duration lease,
    @NotNull @DurationMin(millis = 100) Duration heartbeatInterval,
    @NotNull @DurationMin(seconds = 1) Duration maxStepDuration,
    // Queued jobs start within 5 seconds while a worker is idle (NFR-003).
    @NotNull @DurationMin(millis = 100) @DurationMax(seconds = 4) Duration pollInterval,
    @NotNull Duration retryDelay,
    @DefaultValue("true") boolean worker,
    // A silent holder loses its claim after 15 minutes at the latest (PRD-004 NFR-002).
    @NotNull @DurationMin(seconds = 1) @DurationMax(minutes = 15) Duration claimTtl,
    @NotNull @DurationMin(millis = 100) @DurationMax(minutes = 1) Duration claimExpiryInterval) {}
