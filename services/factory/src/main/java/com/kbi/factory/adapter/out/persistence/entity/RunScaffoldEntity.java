package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code run_scaffold}; inserted once, never changed. */
@Entity
@Table(name = "run_scaffold")
@Immutable
public class RunScaffoldEntity implements Persistable<UUID> {

  @Id private UUID runId;

  private UUID projectId;
  private String starterId;
  private String starterVersion;
  private String lockedPaths;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected RunScaffoldEntity() {
    this(new UUID(0, 0), new UUID(0, 0), "", "", "", Instant.EPOCH);
  }

  /** A new row to insert. */
  public RunScaffoldEntity(
      UUID runId,
      UUID projectId,
      String starterId,
      String starterVersion,
      String lockedPaths,
      Instant createdAt) {
    this.runId = runId;
    this.projectId = projectId;
    this.starterId = starterId;
    this.starterVersion = starterVersion;
    this.lockedPaths = lockedPaths;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    // The factory scaffolds: no person asks for it.
    this.createdBy = "system:orchestrator";
    this.updatedBy = "system:orchestrator";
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

  public String getStarterId() {
    return starterId;
  }

  public String getStarterVersion() {
    return starterVersion;
  }

  public String getLockedPaths() {
    return lockedPaths;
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
