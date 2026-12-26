package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Run;
import org.jspecify.annotations.Nullable;

/** Starts a job on request. */
public interface StartRunUseCase {

  /** Queues a run, as a backfill when a range is given. */
  Run start(Caller caller, JobName job, @Nullable DateRange range);
}
