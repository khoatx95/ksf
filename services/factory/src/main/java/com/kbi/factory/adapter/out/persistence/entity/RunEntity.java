package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** A row of {@code pipeline_run}. */
@Entity
@Table(name = "pipeline_run")
public class RunEntity implements Persistable<UUID> {

  @Id private UUID id;

  private UUID projectId;
  private int runNumber;
  private int inputVersion;
  private String runState;
  private long rowVersion;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected RunEntity() {
    this(new UUID(0, 0), new UUID(0, 0), 0, 0, "", 0, Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public RunEntity(
      UUID id,
      UUID projectId,
      int runNumber,
      int inputVersion,
      String runState,
      long rowVersion,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.projectId = projectId;
    this.runNumber = runNumber;
    this.inputVersion = inputVersion;
    this.runState = runState;
    this.rowVersion = rowVersion;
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

  public UUID getProjectId() {
    return projectId;
  }

  public int getRunNumber() {
    return runNumber;
  }

  public int getInputVersion() {
    return inputVersion;
  }

  public String getRunState() {
    return runState;
  }

  public long getRowVersion() {
    return rowVersion;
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
