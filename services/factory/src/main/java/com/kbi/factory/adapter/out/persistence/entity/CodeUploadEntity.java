package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** A row of {@code code_upload}: the change a run is receiving in parts. */
@Entity
@Table(name = "code_upload")
public class CodeUploadEntity implements Persistable<UUID> {

  @Id private UUID runId;
  private UUID projectId;
  private UUID requestId;
  private UUID claimId;
  private String holderSubject;
  private String payloadSha256;
  private int partCount;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected CodeUploadEntity() {
    this(
        new UUID(0, 0),
        new UUID(0, 0),
        new UUID(0, 0),
        new UUID(0, 0),
        "",
        "",
        0,
        Instant.EPOCH,
        "");
  }

  /** A new row to insert. */
  public CodeUploadEntity(
      UUID runId,
      UUID projectId,
      UUID requestId,
      UUID claimId,
      String holderSubject,
      String payloadSha256,
      int partCount,
      Instant createdAt,
      String actor) {
    this.runId = runId;
    this.projectId = projectId;
    this.requestId = requestId;
    this.claimId = claimId;
    this.holderSubject = holderSubject;
    this.payloadSha256 = payloadSha256;
    this.partCount = partCount;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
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

  public UUID getRequestId() {
    return requestId;
  }

  public UUID getClaimId() {
    return claimId;
  }

  public String getHolderSubject() {
    return holderSubject;
  }

  public String getPayloadSha256() {
    return payloadSha256;
  }

  public int getPartCount() {
    return partCount;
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
