package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code cleared_alarm}; inserted once, never changed. */
@Entity
@Table(name = "cleared_alarm")
@Immutable
public class ClearedAlarmEntity implements Persistable<UUID> {

  @Id private UUID id;

  private UUID runId;
  private UUID projectId;
  private String alarmId;
  private int codeVersionNumber;
  private String alarmSummary;
  private String reason;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected ClearedAlarmEntity() {
    this(new UUID(0, 0), new UUID(0, 0), new UUID(0, 0), "", 0, "", "", Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public ClearedAlarmEntity(
      UUID id,
      UUID runId,
      UUID projectId,
      String alarmId,
      int codeVersionNumber,
      String alarmSummary,
      String reason,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.runId = runId;
    this.projectId = projectId;
    this.alarmId = alarmId;
    this.codeVersionNumber = codeVersionNumber;
    this.alarmSummary = alarmSummary;
    this.reason = reason;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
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

  public UUID getRunId() {
    return runId;
  }

  public UUID getProjectId() {
    return projectId;
  }

  public String getAlarmId() {
    return alarmId;
  }

  public int getCodeVersionNumber() {
    return codeVersionNumber;
  }

  public String getAlarmSummary() {
    return alarmSummary;
  }

  public String getReason() {
    return reason;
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
