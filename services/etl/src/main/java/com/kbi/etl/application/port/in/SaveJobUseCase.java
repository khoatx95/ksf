package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.domain.model.JobDefinition;

/** Defines a job. */
public interface SaveJobUseCase {

  /** Creates the job as version 1, or replaces the version before the given one. */
  JobDefinition save(Caller caller, JobDefinition definition);
}
