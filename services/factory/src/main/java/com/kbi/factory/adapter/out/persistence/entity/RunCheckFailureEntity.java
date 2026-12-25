package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Persistable;

/** A row of {@code run_check_failure}, added once and marked when its rerun is asked. */
@Entity
@Table(name = "run_check_failure")
public class RunCheckFailureEntity implements Persistable<RunCheckFailureKey> {

  @EmbeddedId private RunCheckFailureKey id;

  @Column(updatable = false)
  private UUID projectId;

  private boolean rerunAsked;

  @Column(updatable = false)
  private Instant createdAt;

  private Instant updatedAt;

  @Column(updatable = false)
  private String createdBy;

  private String updatedBy;

  @Transient private boolean stored;

  /** For JPA, which fills the fields after construction. */
  protected RunCheckFailureEntity() {
    this(new RunCheckFailureKey(new UUID(0, 0), "", "", ""), new UUID(0, 0), false, null, "");
  }

  /** A failure heard of at {@code at}. */
  public RunCheckFailureEntity(
      RunCheckFailureKey id,
      UUID projectId,
      boolean rerunAsked,
      @Nullable Instant at,
      String actor) {
    this.id = id;
    this.projectId = projectId;
    this.rerunAsked = rerunAsked;
    this.createdAt = at == null ? Instant.EPOCH : at;
    this.updatedAt = this.createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  @Override
  public RunCheckFailureKey getId() {
    return id;
  }

  @Override
  public boolean isNew() {
    return !stored;
  }

  @PostLoad
  @PostPersist
  void stored() {
    this.stored = true;
  }

  public UUID getProjectId() {
    return projectId;
  }

  public boolean isRerunAsked() {
    return rerunAsked;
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
