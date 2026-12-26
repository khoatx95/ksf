package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.JobSchedule;
import com.kbi.etl.domain.model.JobName;
import java.time.Instant;
import java.util.Optional;

/** When each scheduled job runs next. */
public interface ScheduleStore {

  /** The schedule of the job. */
  Optional<JobSchedule> find(JobName job);

  /** Stores the schedule. */
  void put(JobSchedule schedule, Instant now);
}
