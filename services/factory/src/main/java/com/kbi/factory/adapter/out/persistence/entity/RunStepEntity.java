package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** A row of {@code run_step}; counted through queries. */
@Entity
@Table(name = "run_step")
public class RunStepEntity implements Persistable<RunStepKey> {

  @EmbeddedId private RunStepKey id;

  private int failedAttempts;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected RunStepEntity() {
    this(new RunStepKey(new UUID(0, 0), ""), 0, Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public RunStepEntity(RunStepKey id, int failedAttempts, Instant createdAt, String actor) {
    this.id = id;
    this.failedAttempts = failedAttempts;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  @Override
  public RunStepKey getId() {
    return id;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  public int getFailedAttempts() {
    return failedAttempts;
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
