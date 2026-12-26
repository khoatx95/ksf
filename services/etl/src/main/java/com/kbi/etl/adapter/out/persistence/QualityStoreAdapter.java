package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.RuleResult;
import com.kbi.etl.application.port.out.QualityStore;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.QualityRule.Severity;
import java.sql.Timestamp;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

/** Remembers the results of the quality rules in the database of the service. */
public final class QualityStoreAdapter implements QualityStore {

  private static final String SERVICE = "etl";

  private final JdbcClient jdbc;
  private final TransactionOperations transactions;

  /** Uses the service's data-only role. */
  public QualityStoreAdapter(JdbcClient jdbc, TransactionOperations transactions) {
    this.jdbc = jdbc;
    this.transactions = transactions;
  }

  @Override
  public void record(List<RuleResult> results) {
    transactions.executeWithoutResult(status -> results.forEach(this::save));
  }

  private void save(RuleResult result) {
    jdbc.sql(
            """
            insert into quality_result (dataset_name, rule_name, rule_severity, is_met,
              measured_value, limit_value, checked_at, created_at, updated_at, created_by,
              updated_by)
            values (:dataset, :rule, :severity, :met, :measured, :limit, :at, :at, :at, :by, :by)
            on conflict (dataset_name, rule_name) do update set
              rule_severity = excluded.rule_severity, is_met = excluded.is_met,
              measured_value = excluded.measured_value, limit_value = excluded.limit_value,
              checked_at = excluded.checked_at, updated_at = excluded.updated_at,
              updated_by = excluded.updated_by
            """)
        .param("dataset", result.dataset().value())
        .param("rule", result.rule())
        .param("severity", result.severity().name())
        .param("met", result.isMet())
        .param("measured", result.measured())
        .param("limit", result.limit())
        .param("at", Timestamp.from(result.checkedAt()))
        .param("by", SERVICE)
        .update();
  }

  @Override
  public List<RuleResult> list() {
    return jdbc.sql(
            "select dataset_name, rule_name, rule_severity, is_met, measured_value, limit_value,"
                + " checked_at from quality_result order by dataset_name, rule_name")
        .query((row, number) ->
            new RuleResult(
                new DatasetName(row.getString("dataset_name")),
                row.getString("rule_name"),
                Severity.valueOf(row.getString("rule_severity")),
                row.getBoolean("is_met"),
                row.getLong("measured_value"),
                row.getLong("limit_value"),
                row.getTimestamp("checked_at").toInstant()))
        .list();
  }
}
