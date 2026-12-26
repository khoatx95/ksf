package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunProgress;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.RunTransition;
import com.kbi.etl.domain.model.RunTrigger;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Reads runs from their rows and adds history; shared by the stores of runs. */
final class RunRows {

  private RunRows() {}

  static Run run(ResultSet row, int number) throws SQLException {
    LocalDate from = row.getObject("range_from", LocalDate.class);
    return new Run(
        row.getObject("id", UUID.class),
        new JobName(row.getString("job_name")),
        row.getInt("definition_version"),
        RunTrigger.valueOf(row.getString("trigger_kind")),
        from == null ? null : new DateRange(from, row.getObject("range_to", LocalDate.class)),
        RunState.valueOf(row.getString("run_state")),
        new RunProgress(
            row.getInt("committed_steps"),
            row.getString("step_checkpoint"),
            row.getInt("failed_attempts"),
            row.getString("failure_reason")),
        instant(row, "scheduled_for"),
        row.getTimestamp("created_at").toInstant(),
        instant(row, "started_at"),
        instant(row, "finished_at"));
  }

  static @Nullable Instant instant(ResultSet row, String column) throws SQLException {
    Timestamp value = row.getTimestamp(column);
    return value == null ? null : value.toInstant();
  }

  static @Nullable Timestamp timestamp(@Nullable Instant value) {
    return value == null ? null : Timestamp.from(value);
  }

  /** Adds one entry to the history; the caller holds the row of the run. */
  static void append(JdbcClient jdbc, UUID run, RunTransition transition) {
    jdbc.sql(
            """
            insert into job_run_transition (run_id, entry_no, from_state, event_name, to_state,
              actor_subject, transition_note, occurred_at, created_at, updated_at, created_by,
              updated_by)
            select :run, coalesce(max(entry_no), 0) + 1, :from, :event, :to, :actor, :note, :at,
              :at, :at, :actor, :actor
            from job_run_transition where run_id = :run
            """)
        .param("run", run)
        .param("from", transition.from().name())
        .param("event", transition.event().name())
        .param("to", transition.to().name())
        .param("actor", transition.actor())
        .param("note", transition.note(), Types.VARCHAR)
        .param("at", Timestamp.from(transition.at()))
        .update();
  }
}
