package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.JobName;
import java.time.Instant;

/** The next time of a job's schedule and the expression it was computed from. */
public record JobSchedule(JobName job, String cron, Instant nextFireAt) {}
