package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** A row of {@code run_claim}. */
@Entity
@Table(name = "run_claim")
public class RunClaimEntity implements Persistable<UUID> {

  @Id private UUID runId;

  private UUID projectId;
  private UUID claimId;
  private String holderSubject;
  private String holderSession;
  private Instant claimedAt;
  private Instant expiresAt;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected RunClaimEntity() {
    this(new UUID(0, 0), new UUID(0, 0), new UUID(0, 0), "", "", Instant.EPOCH, Instant.EPOCH);
  }

  /** A new row to insert. */
  public RunClaimEntity(
      UUID runId,
      UUID projectId,
      UUID claimId,
      String holderSubject,
      String holderSession,
      Instant claimedAt,
      Instant expiresAt) {
    this.runId = runId;
    this.projectId = projectId;
    this.claimId = claimId;
    this.holderSubject = holderSubject;
    this.holderSession = holderSession;
    this.claimedAt = claimedAt;
    this.expiresAt = expiresAt;
    this.createdAt = claimedAt;
    this.updatedAt = claimedAt;
    this.createdBy = holderSubject;
    this.updatedBy = holderSubject;
  }

  @Override
  public UUID getId() {
    return runId;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  public UUID getProjectId() {
    return projectId;
  }

  public UUID getClaimId() {
    return claimId;
  }

  public String getHolderSubject() {
    return holderSubject;
  }

  public String getHolderSession() {
    return holderSession;
  }

  public Instant getClaimedAt() {
    return claimedAt;
  }

  public Instant getExpiresAt() {
    return expiresAt;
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
