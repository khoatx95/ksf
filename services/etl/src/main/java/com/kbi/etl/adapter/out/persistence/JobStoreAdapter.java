package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.port.out.JobStore;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.JobName;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Keeps the jobs of administrators and derives those of sources from the source registry. */
public final class JobStoreAdapter implements JobStore {

  private static final String JOBS =
      """
      select * from (
        select v.job_name, v.version_no, v.job_kind, v.schedule_cron, v.depends_on, v.job_options,
          v.is_enabled, v.version_no = j.current_version as is_current
        from job_version v join job j on j.job_name = v.job_name
        union all
        select 'extract-' || v.source_name, v.version_no, 'EXTRACT', v.schedule_cron, '[]'::jsonb,
          v.source_options, v.is_enabled, v.version_no = s.current_version
        from source_version v join source s on s.source_name = v.source_name
        where v.source_type in ('REST_API', 'GRAPHQL_API')
      ) jobs
      """;

  private final JdbcClient jdbc;
  private final TransactionOperations transactions;
  private final AuditRows audit;
  private final JsonMapper json;

  /** Uses the service's data-only role. */
  public JobStoreAdapter(
      JdbcClient jdbc, TransactionOperations transactions, AuditRows audit, JsonMapper json) {
    this.jdbc = jdbc;
    this.transactions = transactions;
    this.audit = audit;
    this.json = json;
  }

  @Override
  public Optional<JobDefinition> find(JobName name) {
    return jdbc.sql(JOBS + " where is_current and job_name = :name")
        .param("name", name.value())
        .query((row, number) -> job(row))
        .optional();
  }

  @Override
  public Optional<JobDefinition> findVersion(JobName name, int version) {
    return jdbc.sql(JOBS + " where job_name = :name and version_no = :version")
        .param("name", name.value())
        .param("version", version)
        .query((row, number) -> job(row))
        .optional();
  }

  @Override
  public List<JobDefinition> list(int limit, @Nullable String after) {
    return jdbc.sql(JOBS + " where is_current and job_name > :after order by job_name limit :limit")
        .param("after", after == null ? "" : after)
        .param("limit", limit)
        .query((row, number) -> job(row))
        .list();
  }

  @Override
  public void save(JobDefinition definition, AuditEvent event) {
    transactions.executeWithoutResult(status -> {
      if (upsert(definition, event) == 0) {
        throw new ConflictException("CONCURRENT_CHANGE", "The job changed; read it and try again");
      }
      jdbc.sql(
              """
              insert into job_version (job_name, version_no, job_kind, schedule_cron,
                depends_on, job_options, is_enabled, created_at, updated_at, created_by,
                updated_by)
              values (:name, :version, :kind, :schedule, :dependsOn::jsonb, :options::jsonb,
                :enabled, :at, :at, :by, :by)
              """)
          .param("name", definition.name().value())
          .param("version", definition.version())
          .param("kind", definition.kind().name())
          .param("schedule", definition.schedule(), Types.VARCHAR)
          .param(
              "dependsOn",
              json.writeValueAsString(definition.dependsOn().stream().map(JobName::value).toList()))
          .param("options", json.writeValueAsString(definition.options()))
          .param("enabled", definition.enabled())
          .param("at", Timestamp.from(event.occurredAt()))
          .param("by", event.actor())
          .update();
      audit.insert(event);
    });
  }

  private int upsert(JobDefinition definition, AuditEvent event) {
    String statement =
        definition.version() == 1
            ? "insert into job (job_name, current_version, created_at, updated_at, created_by,"
                + " updated_by) values (:name, :version, :at, :at, :by, :by)"
                + " on conflict (job_name) do nothing"
            : "update job set current_version = :version, updated_at = :at, updated_by = :by"
                + " where job_name = :name and current_version = :version - 1";
    return jdbc.sql(statement)
        .param("name", definition.name().value())
        .param("version", definition.version())
        .param("at", Timestamp.from(event.occurredAt()))
        .param("by", event.actor())
        .update();
  }

  private JobDefinition job(ResultSet row) throws SQLException {
    List<String> dependsOn =
        json.readValue(row.getString("depends_on"), new TypeReference<List<String>>() {});
    return new JobDefinition(
        new JobName(row.getString("job_name")),
        row.getInt("version_no"),
        JobKind.valueOf(row.getString("job_kind")),
        row.getString("schedule_cron"),
        dependsOn.stream().map(JobName::new).toList(),
        json.readValue(row.getString("job_options"), new TypeReference<Map<String, String>>() {}),
        row.getBoolean("is_enabled"));
  }
}
