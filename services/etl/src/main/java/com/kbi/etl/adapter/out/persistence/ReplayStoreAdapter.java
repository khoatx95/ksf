package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.DeadLetter;
import com.kbi.etl.application.port.out.ReplayStore;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Replay;
import java.sql.Timestamp;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

/** Remembers replays in PostgreSQL. */
public final class ReplayStoreAdapter implements ReplayStore {

  private final JdbcClient jdbc;
  private final TransactionOperations transactions;
  private final AuditRows audit;

  /** Uses the service's data-only role. */
  public ReplayStoreAdapter(JdbcClient jdbc, TransactionOperations transactions, AuditRows audit) {
    this.jdbc = jdbc;
    this.transactions = transactions;
    this.audit = audit;
  }

  @Override
  public Optional<Replay> find(DeadLetter letter) {
    return jdbc.sql(
            "select created_by, created_at from dead_letter_replay where dataset_name = :dataset"
                + " and letter_offset = :offset and failed_at = :failed")
        .param("dataset", letter.dataset().value())
        .param("offset", letter.offset())
        .param("failed", Timestamp.from(letter.failedAt()))
        .query((row, number) ->
            new Replay(
                letter.dataset(),
                letter.offset(),
                letter.failedAt(),
                row.getString("created_by"),
                row.getTimestamp("created_at").toInstant()))
        .optional();
  }

  @Override
  public boolean record(Replay replay, AuditEvent event, Runnable send) {
    Boolean isNew =
        transactions.execute(status -> {
          if (insert(replay) == 0) {
            return false;
          }
          audit.insert(event);
          send.run();
          return true;
        });
    return Boolean.TRUE.equals(isNew);
  }

  private int insert(Replay replay) {
    return jdbc.sql(
            "insert into dead_letter_replay (dataset_name, letter_offset, failed_at, created_at,"
                + " updated_at, created_by, updated_by) values (:dataset, :offset, :failed, :at,"
                + " :at, :by, :by) on conflict do nothing")
        .param("dataset", replay.dataset().value())
        .param("offset", replay.offset())
        .param("failed", Timestamp.from(replay.failedAt()))
        .param("at", Timestamp.from(replay.replayedAt()))
        .param("by", replay.replayedBy())
        .update();
  }
}
