package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Persistable;

/** A row of {@code run_job}; its status changes through queries. */
@Entity
@Table(name = "run_job")
public class RunJobEntity implements Persistable<UUID> {

  @Id private UUID id;

  private UUID runId;
  private UUID projectId;
  private String stepName;
  private String jobStatus;
  private Instant availableAt;
  private @Nullable UUID leaseToken;
  private @Nullable UUID workerId;
  private @Nullable Instant claimedAt;
  private @Nullable Instant leasedUntil;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected RunJobEntity() {
    this(new UUID(0, 0), new UUID(0, 0), new UUID(0, 0), "", "", Instant.EPOCH, Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public RunJobEntity(
      UUID id,
      UUID runId,
      UUID projectId,
      String stepName,
      String jobStatus,
      Instant availableAt,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.runId = runId;
    this.projectId = projectId;
    this.stepName = stepName;
    this.jobStatus = jobStatus;
    this.availableAt = availableAt;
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

  public String getStepName() {
    return stepName;
  }

  public String getJobStatus() {
    return jobStatus;
  }

  public Instant getAvailableAt() {
    return availableAt;
  }

  public @Nullable UUID getLeaseToken() {
    return leaseToken;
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

  public @Nullable UUID getWorkerId() {
    return workerId;
  }

  public @Nullable Instant getClaimedAt() {
    return claimedAt;
  }

  public @Nullable Instant getLeasedUntil() {
    return leasedUntil;
  }
}
