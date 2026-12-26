package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.Run;
import java.time.Instant;

/** The business metrics of the orchestrator. */
public interface RunMetrics {

  /** Counts a run that a worker took for the first time, and how late it was. */
  void started(JobKind kind, Run run, Instant at);

  /** Counts a run that used up its attempts. */
  void failed(JobKind kind);
}
