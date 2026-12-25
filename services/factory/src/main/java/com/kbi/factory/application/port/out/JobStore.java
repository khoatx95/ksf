package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.result.ClaimedJob;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.Optional;

/** The job queue of factory steps (PRD-003 FR-003, FR-004). */
public interface JobStore {

  /**
   * Takes the oldest due job, or one whose lease expired, for this worker until {@code
   * leasedUntil}. No two workers hold the same job.
   */
  Optional<ClaimedJob> claim(Instant now, Instant leasedUntil);

  /**
   * Counts a failed attempt and queues the job again from {@code availableAt}; does nothing when
   * this worker no longer holds it.
   */
  void retry(ClaimedJob job, Instant now, Instant availableAt);

  /**
   * Queues the job again from {@code availableAt} without counting anything: the step waits. Does
   * nothing when this worker no longer holds it.
   */
  void defer(ClaimedJob job, Instant now, Instant availableAt);

  /** How many attempts of this step of the run have failed. */
  int failedAttempts(RunId runId, FactoryStep step);

  /** Extends the leases of this worker's jobs that it took after {@code claimedAfter}. */
  void renewLeases(Instant claimedAfter, Instant leasedUntil);
}
