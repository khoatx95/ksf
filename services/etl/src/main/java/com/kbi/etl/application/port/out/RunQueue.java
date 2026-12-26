package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.ClaimedRun;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunProgress;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The live runs as workers see them. */
public interface RunQueue {

  /** Takes the oldest queued run of one of the kinds and moves it to RUNNING. */
  Optional<ClaimedRun> claim(Set<JobKind> kinds, String worker, Instant now, Instant until);

  /** Renews the leases whose step began after the time. */
  void renew(Set<UUID> leases, Instant begunAfter, Instant until);

  /** Keeps a step's result while the lease is held; false when it is not. */
  boolean commit(ClaimedRun claimed, RunProgress progress, Instant now);

  /** Notes a failed attempt while the lease is held; false when it is not. */
  boolean retry(ClaimedRun claimed, RunProgress progress, Instant now);

  /** At most {@code limit} running runs whose lease ended. */
  List<Run> abandoned(Instant now, int limit);
}
