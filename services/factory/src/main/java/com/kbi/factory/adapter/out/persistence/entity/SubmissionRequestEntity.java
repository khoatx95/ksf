package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code submission_request}; inserted once, never changed. */
@Entity
@Table(name = "submission_request")
@Immutable
public class SubmissionRequestEntity implements Persistable<SubmissionRequestKey> {

  @EmbeddedId private SubmissionRequestKey id;

  private String submissionKind;

  private UUID runId;

  private UUID claimId;

  private String payloadSha256;

  private int versionNumber;

  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected SubmissionRequestEntity() {
    this(
        new SubmissionRequestKey(new UUID(0, 0), new UUID(0, 0)),
        "",
        new UUID(0, 0),
        new UUID(0, 0),
        "",
        0,
        Instant.EPOCH,
        "");
  }

  /** A new row to insert. */
  public SubmissionRequestEntity(
      SubmissionRequestKey id,
      String submissionKind,
      UUID runId,
      UUID claimId,
      String payloadSha256,
      int versionNumber,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.submissionKind = submissionKind;
    this.runId = runId;
    this.claimId = claimId;
    this.payloadSha256 = payloadSha256;
    this.versionNumber = versionNumber;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  @Override
  public SubmissionRequestKey getId() {
    return id;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  public String getSubmissionKind() {
    return submissionKind;
  }

  public UUID getRunId() {
    return runId;
  }

  public UUID getClaimId() {
    return claimId;
  }

  public String getPayloadSha256() {
    return payloadSha256;
  }

  public int getVersionNumber() {
    return versionNumber;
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
