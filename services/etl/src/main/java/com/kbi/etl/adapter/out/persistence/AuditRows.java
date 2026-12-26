package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.domain.model.AuditEvent;
import java.sql.Timestamp;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Writes audit events inside the transaction of the change they record. */
public final class AuditRows {

  private final JdbcClient jdbc;

  /** Writes with the service's role, which can add events but not change them. */
  public AuditRows(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Adds one event. */
  public void insert(AuditEvent event) {
    jdbc.sql(
            "insert into audit_event (id, actor_subject, action_name, target_resource, occurred_at,"
                + " trace_id, created_at, updated_at, created_by, updated_by)"
                + " values (:id, :actor, :action, :target, :at, :trace, :at, :at, :actor, :actor)")
        .param("id", event.id())
        .param("actor", event.actor())
        .param("action", event.action().name())
        .param("target", event.target())
        .param("at", Timestamp.from(event.occurredAt()))
        .param("trace", event.traceId())
        .update();
  }
}
