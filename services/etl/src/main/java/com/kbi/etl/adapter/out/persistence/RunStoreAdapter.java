package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.command.NewRunCommand;
import com.kbi.etl.application.model.command.RunChangeCommand;
import com.kbi.etl.application.port.out.RunStore;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Cursor;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunEvent;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.RunTransition;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

/** Keeps runs and their history in PostgreSQL. */
public final class RunStoreAdapter implements RunStore {

  private final JdbcClient jdbc;
  private final TransactionOperations transactions;
  private final AuditRows audit;
  private final NewRunRows newRuns;

  /** Uses the service's data-only role. */
  public RunStoreAdapter(JdbcClient jdbc, TransactionOperations transactions, AuditRows audit) {
    this.jdbc = jdbc;
    this.transactions = transactions;
    this.audit = audit;
    this.newRuns = new NewRunRows(jdbc);
  }

  @Override
  public boolean create(NewRunCommand command) {
    return Boolean.TRUE.equals(
        transactions.execute(status -> {
          boolean created = newRuns.insert(command);
          AuditEvent event = command.audit();
          if (!created) {
            // A schedule that found a live run stays due and is answered after it (FR-002).
            status.setRollbackOnly();
          } else if (event != null) {
            audit.insert(event);
          }
          return created;
        }));
  }

  @Override
  public Optional<Run> find(UUID id) {
    return jdbc.sql("select * from job_run where id = :id")
        .param("id", id)
        .query(RunRows::run)
        .optional();
  }

  @Override
  public List<Run> list(JobName job, int limit, @Nullable String before) {
    Position position = before == null ? Position.LATEST : Position.parse(before);
    return jdbc.sql(
            "select * from job_run where job_name = :job and (created_at, id) < (:at, :id)"
                + " order by created_at desc, id desc limit :limit")
        .param("job", job.value())
        .param("at", Timestamp.from(position.at()))
        .param("id", position.id())
        .param("limit", limit)
        .query(RunRows::run)
        .list();
  }

  @Override
  public String position(Run run) {
    return new Position(run.createdAt(), run.id()).toString();
  }

  @Override
  public Optional<Run> latest(JobName job) {
    return list(job, 1, null).stream().findFirst();
  }

  @Override
  public List<Run> latestFinished() {
    return jdbc.sql(
            "select distinct on (job_name) * from job_run"
                + " where run_state not in ('QUEUED', 'RUNNING')"
                + " order by job_name, created_at desc, id desc")
        .query(RunRows::run)
        .list();
  }

  @Override
  public boolean isRead(JobName reader, UUID input) {
    return jdbc.sql(
            "select exists (select 1 from job_run_input i join job_run r on r.id = i.run_id"
                + " where i.input_run_id = :input and r.job_name = :reader)")
        .param("input", input)
        .param("reader", reader.value())
        .query(Boolean.class)
        .single();
  }

  @Override
  public List<RunTransition> history(UUID id) {
    return jdbc.sql("select * from job_run_transition where run_id = :id order by entry_no")
        .param("id", id)
        .query((row, number) ->
            new RunTransition(
                RunState.valueOf(row.getString("from_state")),
                RunEvent.valueOf(row.getString("event_name")),
                RunState.valueOf(row.getString("to_state")),
                row.getString("actor_subject"),
                row.getString("transition_note"),
                row.getTimestamp("occurred_at").toInstant()))
        .list();
  }

  @Override
  public void apply(RunChangeCommand command) {
    try {
      transactions.executeWithoutResult(status -> {
        if (update(command) == 0) {
          throw new ConflictException(
              "CONCURRENT_CHANGE", "The run changed; read it and try again");
        }
        RunTransition transition = command.transition();
        RunRows.append(jdbc, command.after().id(), transition);
        String cursor = command.cursor();
        if (cursor != null) {
          CursorRows.put(
              jdbc, new Cursor(command.after().job(), cursor, transition.at(), transition.actor()));
        }
        AuditEvent event = command.audit();
        if (event != null) {
          audit.insert(event);
        }
      });
    } catch (DuplicateKeyException e) {
      throw new ConflictException("RUN_LIVE", "The job has a live run", e);
    }
  }

  private int update(RunChangeCommand command) {
    Run after = command.after();
    return jdbc.sql(
            """
            update job_run set run_state = :state, failed_attempts = :attempts,
              failure_reason = :reason, started_at = :startedAt, finished_at = :finishedAt,
              worker_name = null, lease_token = null, lease_until = null, step_began_at = null,
              updated_at = :at, updated_by = :by
            where id = :id and run_state = :before
              and (:lease::uuid is null or lease_token = :lease::uuid)
              and (:event <> 'WORKER_LOST' or :lease::uuid is not null or lease_until < :at)
            """)
        .param("state", after.state().name())
        .param("attempts", after.progress().attempts())
        .param("reason", after.progress().failure(), Types.VARCHAR)
        .param("startedAt", RunRows.timestamp(after.startedAt()), Types.TIMESTAMP)
        .param("finishedAt", RunRows.timestamp(after.finishedAt()), Types.TIMESTAMP)
        .param("at", Timestamp.from(command.transition().at()))
        .param("by", command.transition().actor())
        .param("id", after.id())
        .param("before", command.before().name())
        .param("lease", command.lease(), Types.OTHER)
        .param("event", command.transition().event().name())
        .update();
  }
}
