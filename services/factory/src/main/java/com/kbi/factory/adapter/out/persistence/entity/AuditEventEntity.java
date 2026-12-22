package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code audit_event}; inserted once, never changed. */
@Entity
@Table(name = "audit_event")
@Immutable
public class AuditEventEntity implements Persistable<UUID> {

  @Id private UUID id;
  private UUID projectId;
  private String actorSubject;
  private String actionName;
  private String targetResource;
  private Instant occurredAt;
  private String traceId;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected AuditEventEntity() {
    this(new UUID(0, 0), new UUID(0, 0), "", "", "", Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public AuditEventEntity(
      UUID id,
      UUID projectId,
      String actorSubject,
      String actionName,
      String target,
      Instant occurredAt,
      String traceId) {
    this.id = id;
    this.projectId = projectId;
    this.actorSubject = actorSubject;
    this.actionName = actionName;
    this.targetResource = target;
    this.occurredAt = occurredAt;
    this.traceId = traceId;
    this.createdAt = occurredAt;
    this.updatedAt = occurredAt;
    this.createdBy = actorSubject;
    this.updatedBy = actorSubject;
  }

  @Override
  public UUID getId() {
    return id;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  public UUID getProjectId() {
    return projectId;
  }

  public String getActorSubject() {
    return actorSubject;
  }

  public String getActionName() {
    return actionName;
  }

  public String getTargetResource() {
    return targetResource;
  }

  public Instant getOccurredAt() {
    return occurredAt;
  }

  public String getTraceId() {
    return traceId;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public String getCreatedBy() {
    return createdBy;
  }

  public String getUpdatedBy() {
    return updatedBy;
  }
}
