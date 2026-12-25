package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Persistable;

/** A row of {@code run_main}; inserted once, never changed. */
@Entity
@Table(name = "run_main")
@Immutable
public class RunMainEntity implements Persistable<RunMainKey> {

  @EmbeddedId private RunMainKey id;

  private UUID projectId;
  private int redoNumber;
  private String commitSha;
  private boolean atScaffold;
  private @Nullable Integer reappliedVersion;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected RunMainEntity() {
    this(new RunMainKey(new UUID(0, 0), 0), new UUID(0, 0), 0, "", false, null, Instant.EPOCH);
  }

  /** A new row to insert. */
  public RunMainEntity(
      RunMainKey id,
      UUID projectId,
      int redoNumber,
      String commitSha,
      boolean atScaffold,
      @Nullable Integer reappliedVersion,
      Instant createdAt) {
    this.id = id;
    this.projectId = projectId;
    this.redoNumber = redoNumber;
    this.commitSha = commitSha;
    this.atScaffold = atScaffold;
    this.reappliedVersion = reappliedVersion;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = "system:orchestrator";
    this.updatedBy = "system:orchestrator";
  }

  @Override
  public RunMainKey getId() {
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

  public int getRedoNumber() {
    return redoNumber;
  }

  public String getCommitSha() {
    return commitSha;
  }

  public boolean isAtScaffold() {
    return atScaffold;
  }

  public @Nullable Integer getReappliedVersion() {
    return reappliedVersion;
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
