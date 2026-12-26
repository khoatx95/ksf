package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.port.out.SchemaStore;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceSchema;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

/** Keeps the schemas of the sources in PostgreSQL. */
public final class SchemaStoreAdapter implements SchemaStore {

  private final JdbcClient jdbc;
  private final TransactionOperations transactions;
  private final AuditRows audit;

  /** Uses the service's data-only role. */
  public SchemaStoreAdapter(JdbcClient jdbc, TransactionOperations transactions, AuditRows audit) {
    this.jdbc = jdbc;
    this.transactions = transactions;
    this.audit = audit;
  }

  @Override
  public Optional<SourceSchema> latest(SourceName source) {
    return jdbc.sql(
            "select * from source_schema where source_name = :name order by version_no desc limit"
                + " 1")
        .param("name", source.value())
        .query((row, number) -> schema(row))
        .optional();
  }

  @Override
  public Optional<SourceSchema> find(SourceName source, int version) {
    return jdbc.sql(
            "select * from source_schema where source_name = :name and version_no = :version")
        .param("name", source.value())
        .param("version", version)
        .query((row, number) -> schema(row))
        .optional();
  }

  private static SourceSchema schema(ResultSet row) throws SQLException {
    return new SourceSchema(
        new SourceName(row.getString("source_name")),
        row.getInt("version_no"),
        row.getString("schema_document"),
        row.getTimestamp("created_at").toInstant(),
        row.getString("created_by"));
  }

  @Override
  public void insert(SourceSchema schema, AuditEvent event) {
    try {
      transactions.executeWithoutResult(status -> {
        jdbc.sql(
                "insert into source_schema (source_name, version_no, schema_document,"
                    + " created_at, updated_at, created_by, updated_by)"
                    + " values (:name, :version, :document::jsonb, :at, :at, :by, :by)")
            .param("name", schema.source().value())
            .param("version", schema.version())
            .param("document", schema.document())
            .param("at", Timestamp.from(schema.changedAt()))
            .param("by", schema.changedBy())
            .update();
        audit.insert(event);
      });
    } catch (DuplicateKeyException e) {
      throw new ConflictException(
          "CONCURRENT_CHANGE", "The schema changed; read it and try again", e);
    }
  }
}
