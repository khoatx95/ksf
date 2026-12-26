package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.domain.model.Cursor;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobName;

/** Reads jobs and their cursors. */
public interface ReadJobsUseCase {

  /** The job in its current version. */
  JobDefinition read(Caller caller, JobName name);

  /** One page of the jobs, in name order. */
  Page<JobDefinition> list(Caller caller, PageQuery query);

  /** Where the cursor of the job stands. */
  Cursor cursor(Caller caller, JobName name);
}
