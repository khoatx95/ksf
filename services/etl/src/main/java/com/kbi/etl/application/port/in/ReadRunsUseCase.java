package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.RunDetails;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Run;
import java.util.UUID;

/** Reads runs. */
public interface ReadRunsUseCase {

  /** The run with its history. */
  RunDetails read(Caller caller, UUID id);

  /** One page of the runs of a job, newest first. */
  Page<Run> list(Caller caller, JobName job, PageQuery query);
}
