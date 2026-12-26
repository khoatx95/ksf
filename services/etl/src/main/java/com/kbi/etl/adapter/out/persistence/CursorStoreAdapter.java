package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.port.out.CursorStore;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Cursor;
import com.kbi.etl.domain.model.JobName;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

/** Keeps the cursors in PostgreSQL. */
public final class CursorStoreAdapter implements CursorStore {

  private final JdbcClient jdbc;
  private final TransactionOperations transactions;
  private final AuditRows audit;

  /** Uses the service's data-only role. */
  public CursorStoreAdapter(JdbcClient jdbc, TransactionOperations transactions, AuditRows audit) {
    this.jdbc = jdbc;
    this.transactions = transactions;
    this.audit = audit;
  }

  @Override
  public Optional<Cursor> find(JobName job) {
    return jdbc.sql("select * from job_cursor where job_name = :job")
        .param("job", job.value())
        .query((row, number) ->
            new Cursor(
                job,
                row.getString("cursor_position"),
                row.getTimestamp("updated_at").toInstant(),
                row.getString("updated_by")))
        .optional();
  }

  @Override
  public void reset(Cursor cursor, AuditEvent event) {
    transactions.executeWithoutResult(status -> {
      boolean live =
          jdbc.sql(
                  "select exists (select 1 from job_run where job_name = :job"
                      + " and run_state in ('QUEUED', 'RUNNING'))")
              .param("job", cursor.job().value())
              .query(Boolean.class)
              .single();
      if (live) {
        throw new ConflictException("RUN_LIVE", "The job has a live run; stop it first");
      }
      CursorRows.put(jdbc, cursor);
      audit.insert(event);
    });
  }
}
