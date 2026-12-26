package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.command.NewRunCommand;
import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.Run;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Writes a new run with its inputs and its schedule, inside the caller's transaction. */
final class NewRunRows {

  private final JdbcClient jdbc;

  NewRunRows(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** False when another run is live or another instance answered the schedule; then roll back. */
  boolean insert(NewRunCommand command) {
    if (!advance(command) || !insertRun(command)) {
      return false;
    }
    command.inputs().forEach(input -> insertInput(command, input));
    return true;
  }

  private boolean advance(NewRunCommand command) {
    NewRunCommand.ScheduleAdvance advance = command.advance();
    return advance == null
        || jdbc.sql(
                    "update job_schedule set next_fire_at = :to, updated_at = :at,"
                        + " updated_by = :by where job_name = :job and next_fire_at = :from")
                .param("to", Timestamp.from(advance.to()))
                .param("at", Timestamp.from(command.run().createdAt()))
                .param("by", command.actor())
                .param("job", command.run().job().value())
                .param("from", Timestamp.from(advance.from()))
                .update()
            == 1;
  }

  private boolean insertRun(NewRunCommand command) {
    Run run = command.run();
    DateRange range = run.range();
    return jdbc.sql(
                """
                insert into job_run (id, job_name, definition_version, job_kind, trigger_kind,
                  range_from, range_to, run_state, committed_steps, failed_attempts, scheduled_for,
                  created_at, updated_at, created_by, updated_by)
                values (:id, :job, :version, :kind, :trigger, :rangeFrom, :rangeTo, 'QUEUED', 0, 0,
                  :scheduledFor, :at, :at, :by, :by)
                on conflict (job_name) where run_state in ('QUEUED', 'RUNNING') do nothing
                """)
            .param("id", run.id())
            .param("job", run.job().value())
            .param("version", run.definitionVersion())
            .param("kind", command.kind().name())
            .param("trigger", run.trigger().name())
            .param("rangeFrom", range == null ? null : range.from(), Types.DATE)
            .param("rangeTo", range == null ? null : range.to(), Types.DATE)
            .param("scheduledFor", RunRows.timestamp(run.scheduledFor()), Types.TIMESTAMP)
            .param("at", Timestamp.from(run.createdAt()))
            .param("by", command.actor())
            .update()
        == 1;
  }

  private void insertInput(NewRunCommand command, UUID input) {
    jdbc.sql(
            "insert into job_run_input (run_id, input_run_id, created_at, updated_at, created_by,"
                + " updated_by) values (:run, :input, :at, :at, :by, :by)")
        .param("run", command.run().id())
        .param("input", input)
        .param("at", Timestamp.from(command.run().createdAt()))
        .param("by", command.actor())
        .update();
  }
}
