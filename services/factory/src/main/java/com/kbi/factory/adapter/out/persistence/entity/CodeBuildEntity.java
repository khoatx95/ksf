package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Persistable;

/** A row of {@code code_build}; its progress changes through queries. */
@Entity
@Table(name = "code_build")
public class CodeBuildEntity implements Persistable<UUID> {

  @Id private UUID id;

  private UUID projectId;
  private UUID runId;
  private int versionNumber;
  private String buildStatus;
  private Instant availableAt;
  private @Nullable Instant claimedAt;
  private @Nullable Instant heartbeatAt;
  private @Nullable Instant finishedAt;
  @Embedded private BuildFindings findings;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected CodeBuildEntity() {
    this(new UUID(0, 0), new UUID(0, 0), new UUID(0, 0), 0, Instant.EPOCH, "");
  }

  /** A new queued attempt. */
  public CodeBuildEntity(
      UUID id, UUID projectId, UUID runId, int versionNumber, Instant availableAt, String actor) {
    this.id = id;
    this.projectId = projectId;
    this.runId = runId;
    this.versionNumber = versionNumber;
    this.buildStatus = "QUEUED";
    this.availableAt = availableAt;
    this.findings = new BuildFindings("", "", "");
    this.createdAt = availableAt;
    this.updatedAt = availableAt;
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

  public UUID getRunId() {
    return runId;
  }

  public int getVersionNumber() {
    return versionNumber;
  }

  public String getBuildStatus() {
    return buildStatus;
  }

  public Instant getAvailableAt() {
    return availableAt;
  }

  public @Nullable Instant getClaimedAt() {
    return claimedAt;
  }

  public @Nullable Instant getHeartbeatAt() {
    return heartbeatAt;
  }

  public @Nullable Instant getFinishedAt() {
    return finishedAt;
  }

  public String getErrors() {
    return findings.getErrors();
  }

  public String getMissingLibraries() {
    return findings.getMissingLibraries();
  }

  public String getBuildLog() {
    return findings.getBuildLog();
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
