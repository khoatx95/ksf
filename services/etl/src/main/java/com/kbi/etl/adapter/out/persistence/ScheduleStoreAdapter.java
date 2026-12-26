package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.JobSchedule;
import com.kbi.etl.application.port.out.ScheduleStore;
import com.kbi.etl.domain.model.JobName;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Keeps the next time of each schedule in PostgreSQL. */
public final class ScheduleStoreAdapter implements ScheduleStore {

  private static final String ACTOR = "system:orchestrator";

  private final JdbcClient jdbc;

  /** Uses the service's data-only role. */
  public ScheduleStoreAdapter(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<JobSchedule> find(JobName job) {
    return jdbc.sql("select * from job_schedule where job_name = :job")
        .param("job", job.value())
        .query((row, number) ->
            new JobSchedule(
                job, row.getString("schedule_cron"), row.getTimestamp("next_fire_at").toInstant()))
        .optional();
  }

  @Override
  public void put(JobSchedule schedule, Instant now) {
    jdbc.sql(
            """
            insert into job_schedule (job_name, schedule_cron, next_fire_at, created_at, updated_at,
              created_by, updated_by)
            values (:job, :cron, :next, :at, :at, :by, :by)
            on conflict (job_name) do update set schedule_cron = excluded.schedule_cron,
              next_fire_at = excluded.next_fire_at, updated_at = excluded.updated_at
            """)
        .param("job", schedule.job().value())
        .param("cron", schedule.cron())
        .param("next", Timestamp.from(schedule.nextFireAt()))
        .param("at", Timestamp.from(now))
        .param("by", ACTOR)
        .update();
  }
}
