package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** A row of {@code code_review}, written once. */
@Entity
@Table(name = "code_review")
public class CodeReviewEntity implements Persistable<UUID> {

  @Id private UUID buildId;

  private UUID projectId;
  private UUID runId;
  private int versionNumber;
  private String treeSha256;
  private boolean blocking;
  @Embedded private ReviewContent content;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected CodeReviewEntity() {
    this(
        new UUID(0, 0),
        new ReviewSubject(new UUID(0, 0), new UUID(0, 0), 0, "", false),
        new ReviewContent("", "", ""),
        Instant.EPOCH,
        "");
  }

  /** The review of one build. */
  public CodeReviewEntity(
      UUID buildId, ReviewSubject subject, ReviewContent content, Instant at, String actor) {
    this.buildId = buildId;
    this.projectId = subject.projectId();
    this.runId = subject.runId();
    this.versionNumber = subject.versionNumber();
    this.treeSha256 = subject.treeSha256();
    this.blocking = subject.blocking();
    this.content = content;
    this.createdAt = at;
    this.updatedAt = at;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  @Override
  public UUID getId() {
    return buildId;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  public UUID getProjectId() {
    return projectId;
  }

  public UUID getRunId() {
    return runId;
  }

  public int getVersionNumber() {
    return versionNumber;
  }

  public String getTreeSha256() {
    return treeSha256;
  }

  public boolean isBlocking() {
    return blocking;
  }

  public String getFindings() {
    return content.getFindings();
  }

  public String getRules() {
    return content.getRules();
  }

  public String getDeletedTests() {
    return content.getDeletedTests();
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
