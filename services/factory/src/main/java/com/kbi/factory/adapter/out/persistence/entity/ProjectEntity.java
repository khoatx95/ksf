package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** A row of {@code project}. */
@Entity
@Table(name = "project")
public class ProjectEntity implements Persistable<UUID> {

  @Id private UUID id;
  private String projectName;
  private boolean requiresSecondApprover;
  private long rowVersion;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;
  @Transient private boolean fresh;

  /** For JPA, which fills the fields after construction. */
  protected ProjectEntity() {
    this(new UUID(0, 0), "", false, Instant.EPOCH, "");
    this.fresh = false;
  }

  /** A row to insert. */
  public ProjectEntity(
      UUID id,
      String projectName,
      boolean requiresSecondApprover,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.projectName = projectName;
    this.requiresSecondApprover = requiresSecondApprover;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
    this.fresh = true;
  }

  @Override
  public UUID getId() {
    return id;
  }

  @Override
  public boolean isNew() {
    return fresh;
  }

  public String getProjectName() {
    return projectName;
  }

  public boolean isRequiresSecondApprover() {
    return requiresSecondApprover;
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
