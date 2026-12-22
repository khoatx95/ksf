package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** A row of {@code project_member}. */
@Entity
@Table(name = "project_member")
public class ProjectMemberEntity implements Persistable<ProjectMemberKey> {

  @EmbeddedId private ProjectMemberKey id;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;
  @Transient private boolean fresh;

  /** For JPA, which fills the fields after construction. */
  protected ProjectMemberEntity() {
    this(new ProjectMemberKey(new UUID(0, 0), "", ""), Instant.EPOCH, "");
    this.fresh = false;
  }

  /** A row to insert. */
  public ProjectMemberEntity(ProjectMemberKey id, Instant createdAt, String actor) {
    this.id = id;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
    this.fresh = true;
  }

  @Override
  public ProjectMemberKey getId() {
    return id;
  }

  @Override
  public boolean isNew() {
    return fresh;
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
