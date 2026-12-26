package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Classification;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.SecretReference;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceDefinition;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceType;
import java.net.URI;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Keeps sources and their versions in PostgreSQL. */
public final class SourceStoreAdapter implements SourceStore {

  private static final String CURRENT =
      "select v.* from source s join source_version v"
          + " on v.source_name = s.source_name and v.version_no = s.current_version";

  private final JdbcClient jdbc;
  private final TransactionOperations transactions;
  private final AuditRows audit;
  private final JsonMapper json;

  /** Uses the service's data-only role. */
  public SourceStoreAdapter(
      JdbcClient jdbc, TransactionOperations transactions, AuditRows audit, JsonMapper json) {
    this.jdbc = jdbc;
    this.transactions = transactions;
    this.audit = audit;
    this.json = json;
  }

  @Override
  public void insert(Source source, AuditEvent event) {
    try {
      transactions.executeWithoutResult(status -> {
        jdbc.sql(
                "insert into source (source_name, current_version, created_at, updated_at,"
                    + " created_by, updated_by) values (:name, 1, :at, :at, :by, :by)")
            .param("name", source.name().value())
            .param("at", Timestamp.from(source.changedAt()))
            .param("by", source.changedBy())
            .update();
        insertVersion(source);
        audit.insert(event);
      });
    } catch (DuplicateKeyException e) {
      throw new ConflictException("SOURCE_NAME_TAKEN", "A source with this name exists", e);
    }
  }

  @Override
  public void update(Source source, AuditEvent event) {
    transactions.executeWithoutResult(status -> {
      int changed =
          jdbc.sql(
                  "update source set current_version = :next, updated_at = :at, updated_by = :by"
                      + " where source_name = :name and current_version = :next - 1")
              .param("next", source.version())
              .param("at", Timestamp.from(source.changedAt()))
              .param("by", source.changedBy())
              .param("name", source.name().value())
              .update();
      if (changed == 0) {
        throw new ConflictException(
            "CONCURRENT_CHANGE", "The source changed; read it and try again");
      }
      insertVersion(source);
      audit.insert(event);
    });
  }

  private void insertVersion(Source source) {
    SourceDefinition definition = source.definition();
    jdbc.sql(
            """
            insert into source_version (source_name, version_no, source_type, endpoint_uri,
              dataset_name, schedule_cron, owner_contact, ordering_key, data_classification,
              credential_path, source_options, is_enabled, created_at, updated_at, created_by,
              updated_by)
            values (:name, :version, :type, :endpoint, :dataset, :schedule, :owner, :orderingKey,
              :classification, :credential, :options::jsonb, :enabled, :at, :at, :by, :by)
            """)
        .param("name", source.name().value())
        .param("version", source.version())
        .param("type", definition.type().name())
        .param("endpoint", text(definition.endpoint()), Types.VARCHAR)
        .param("dataset", definition.dataset().value())
        .param("schedule", definition.schedule(), Types.VARCHAR)
        .param("owner", definition.owner())
        .param("orderingKey", definition.orderingKey(), Types.VARCHAR)
        .param("classification", definition.classification().name())
        .param(
            "credential",
            definition.credential() == null ? null : definition.credential().path(),
            Types.VARCHAR)
        .param("options", json.writeValueAsString(definition.options()))
        .param("enabled", definition.enabled())
        .param("at", Timestamp.from(source.changedAt()))
        .param("by", source.changedBy())
        .update();
  }

  private static @Nullable String text(@Nullable URI value) {
    return value == null ? null : value.toString();
  }

  @Override
  public Optional<Source> find(SourceName name) {
    return jdbc.sql(CURRENT + " where s.source_name = :name")
        .param("name", name.value())
        .query((row, number) -> source(row))
        .optional();
  }

  @Override
  public Optional<Source> findVersion(SourceName name, int version) {
    return jdbc.sql(
            "select v.* from source_version v where v.source_name = :name and v.version_no = :no")
        .param("name", name.value())
        .param("no", version)
        .query((row, number) -> source(row))
        .optional();
  }

  @Override
  public List<Source> list(int limit, @Nullable String after) {
    return jdbc.sql(CURRENT + " where s.source_name > :after order by s.source_name limit :limit")
        .param("after", after == null ? "" : after)
        .param("limit", limit)
        .query((row, number) -> source(row))
        .list();
  }

  @Override
  public List<Source> enabled(SourceType type) {
    return jdbc.sql(
            CURRENT + " where v.source_type = :type and v.is_enabled order by s.source_name")
        .param("type", type.name())
        .query((row, number) -> source(row))
        .list();
  }

  private Source source(ResultSet row) throws SQLException {
    String endpoint = row.getString("endpoint_uri");
    String credential = row.getString("credential_path");
    SourceDefinition definition =
        new SourceDefinition(
            SourceType.valueOf(row.getString("source_type")),
            endpoint == null ? null : URI.create(endpoint),
            new DatasetName(row.getString("dataset_name")),
            row.getString("schedule_cron"),
            row.getString("owner_contact"),
            row.getString("ordering_key"),
            Classification.valueOf(row.getString("data_classification")),
            credential == null ? null : new SecretReference(credential),
            options(row.getString("source_options")),
            row.getBoolean("is_enabled"));
    return new Source(
        new SourceName(row.getString("source_name")),
        row.getInt("version_no"),
        definition,
        row.getTimestamp("created_at").toInstant(),
        row.getString("created_by"));
  }

  private Map<String, String> options(String text) {
    return json.readValue(text, new TypeReference<Map<String, String>>() {});
  }
}
