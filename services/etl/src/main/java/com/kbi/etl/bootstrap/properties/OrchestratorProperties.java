package com.kbi.etl.bootstrap.properties;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How the orchestrator works (PRD-016).
 *
 * @param workers how many runs this container works on at the same time
 * @param planInterval how often due runs are looked for
 * @param pollInterval how often an idle worker asks for work
 * @param lease how long a worker may be silent before its run is given to another
 * @param heartbeatInterval how often leases are renewed
 * @param maxStepDuration a step that takes longer loses its lease
 * @param retryDelay the pause before the second attempt of a step
 */
@Validated
@ConfigurationProperties("etl.orchestrator")
public record OrchestratorProperties(
    @Min(1) @Max(64) int workers,
    @NotNull @DurationMin(millis = 10) @DurationMax(seconds = 30) Duration planInterval,
    @NotNull @DurationMin(millis = 10) @DurationMax(seconds = 30) Duration pollInterval,
    @NotNull @DurationMin(seconds = 1) @DurationMax(seconds = 90) Duration lease,
    @NotNull @DurationMin(millis = 100) Duration heartbeatInterval,
    @NotNull @DurationMin(seconds = 1) Duration maxStepDuration,
    @NotNull @DurationMin(millis = 1) @DurationMax(minutes = 5) Duration retryDelay) {

  /** A step is tried this often (NFR-003). */
  public static final int MAX_ATTEMPTS = 3;

  /** Refuses a lease that a single late heartbeat would lose. */
  @AssertTrue(message = "the lease must cover three heartbeats")
  public boolean isLeaseLongEnough() {
    return lease.compareTo(heartbeatInterval.multipliedBy(3)) >= 0;
  }
}
