package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.MartResult;
import com.kbi.etl.application.model.result.MartState;
import com.kbi.etl.application.port.out.MartStore;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

/** Remembers the marts in the database of the service. */
public final class MartStoreAdapter implements MartStore {

  private static final String SERVICE = "etl";
  private static final String SEPARATOR = "\n";

  private final JdbcClient jdbc;
  private final TransactionOperations transactions;

  /** Uses the service's data-only role. */
  public MartStoreAdapter(JdbcClient jdbc, TransactionOperations transactions) {
    this.jdbc = jdbc;
    this.transactions = transactions;
  }

  @Override
  public void record(List<MartResult> results, Instant at) {
    transactions.executeWithoutResult(status -> {
      results.forEach(result -> save(result, at));
      jdbc.sql("delete from mart where updated_at < :at").param("at", Timestamp.from(at)).update();
    });
  }

  private void save(MartResult result, Instant at) {
    boolean isPublished = result.failures().isEmpty();
    jdbc.sql(
            """
            insert into mart (mart_name, owner_name, refreshed_within_seconds, refreshed_at,
              row_count, failed_tests, created_at, updated_at, created_by, updated_by)
            values (:name, :owner, :within, :refreshed, :rows, :failures, :at, :at, :by, :by)
            on conflict (mart_name) do update set owner_name = excluded.owner_name,
              refreshed_within_seconds = excluded.refreshed_within_seconds,
              refreshed_at = coalesce(excluded.refreshed_at, mart.refreshed_at),
              row_count = case when excluded.refreshed_at is null
                then mart.row_count else excluded.row_count end,
              failed_tests = excluded.failed_tests, updated_at = excluded.updated_at,
              updated_by = excluded.updated_by
            """)
        .param("name", result.name())
        .param("owner", result.owner())
        .param("within", result.refreshedWithin().toSeconds())
        .param("refreshed", isPublished ? Timestamp.from(at) : null, Types.TIMESTAMP)
        .param("rows", result.rows())
        .param("failures", String.join(SEPARATOR, result.failures()))
        .param("at", Timestamp.from(at))
        .param("by", SERVICE)
        .update();
  }

  @Override
  public List<MartState> list() {
    return jdbc.sql(
            "select mart_name, owner_name, refreshed_within_seconds, refreshed_at, row_count,"
                + " failed_tests from mart order by mart_name")
        .query((row, number) -> {
          Timestamp refreshed = row.getTimestamp("refreshed_at");
          return new MartState(
              row.getString("mart_name"),
              row.getString("owner_name"),
              Duration.ofSeconds(row.getLong("refreshed_within_seconds")),
              refreshed == null ? null : refreshed.toInstant(),
              row.getLong("row_count"),
              row.getString("failed_tests").lines().toList());
        })
        .list();
  }
}
