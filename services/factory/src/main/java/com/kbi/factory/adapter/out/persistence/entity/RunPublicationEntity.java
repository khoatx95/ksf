package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A row of {@code run_publication}, one for each run that began to publish. */
@Entity
@Table(name = "run_publication")
public class RunPublicationEntity {

  @Id private UUID runId;

  @Column(updatable = false)
  private UUID projectId;

  @Embedded private PublishedBranch branch;

  @Embedded private PublishedOutcome outcome;

  @Column(updatable = false)
  private Instant createdAt;

  private Instant updatedAt;

  @Column(updatable = false)
  private String createdBy;

  private String updatedBy;

  /** Written by the look at the pull request alone, never by publishing. */
  @Column(insertable = false, updatable = false)
  private @Nullable String unreviewedCommit;

  /** For JPA, which fills the fields after construction. */
  protected RunPublicationEntity() {
    this(
        new UUID(0, 0),
        new UUID(0, 0),
        new PublishedBranch("", "", 0, null, null, null),
        new PublishedOutcome("", null, null, null),
        Instant.EPOCH,
        "");
  }

  /** A row as it is written at {@code at}; what was set when it was first written stays. */
  public RunPublicationEntity(
      UUID runId,
      UUID projectId,
      PublishedBranch branch,
      PublishedOutcome outcome,
      Instant at,
      String actor) {
    this.runId = runId;
    this.projectId = projectId;
    this.branch = branch;
    this.outcome = outcome;
    this.createdAt = at;
    this.updatedAt = at;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  public UUID getRunId() {
    return runId;
  }

  public UUID getProjectId() {
    return projectId;
  }

  public PublishedBranch getBranch() {
    return branch;
  }

  public PublishedOutcome getOutcome() {
    return outcome;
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

  public @Nullable String getUnreviewedCommit() {
    return unreviewedCommit;
  }
}
