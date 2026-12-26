package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.port.out.AuditStore;
import com.kbi.etl.domain.exception.InvalidCursorException;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.AuditEvent;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Reads and extends the audit trail in PostgreSQL. */
public final class AuditStoreAdapter implements AuditStore {

  private final JdbcClient jdbc;
  private final AuditRows rows;

  /** Uses the service's data-only role. */
  public AuditStoreAdapter(JdbcClient jdbc, AuditRows rows) {
    this.jdbc = jdbc;
    this.rows = rows;
  }

  @Override
  public void append(AuditEvent event) {
    rows.insert(event);
  }

  @Override
  public List<AuditEvent> list(int limit, @Nullable String before) {
    Position position = before == null ? Position.LATEST : Position.parse(before);
    return jdbc.sql(
            "select * from audit_event where (occurred_at, id) < (:at, :id)"
                + " order by occurred_at desc, id desc limit :limit")
        .param("at", Timestamp.from(position.at()))
        .param("id", position.id())
        .param("limit", limit)
        .query((row, number) ->
            new AuditEvent(
                row.getObject("id", UUID.class),
                row.getString("actor_subject"),
                AuditAction.valueOf(row.getString("action_name")),
                row.getString("target_resource"),
                row.getTimestamp("occurred_at").toInstant(),
                row.getString("trace_id")))
        .list();
  }

  @Override
  public String position(AuditEvent event) {
    return event.occurredAt() + "_" + event.id();
  }

  private record Position(Instant at, UUID id) {

    private static final Position LATEST =
        new Position(Instant.parse("9999-01-01T00:00:00Z"), new UUID(-1, -1));

    private static Position parse(String text) {
      int split = text.indexOf('_');
      try {
        return new Position(
            Instant.parse(text.substring(0, Math.max(split, 0))),
            UUID.fromString(text.substring(split + 1)));
      } catch (DateTimeParseException | IllegalArgumentException e) {
        throw new InvalidCursorException(e);
      }
    }
  }
}
