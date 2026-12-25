package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** The one row of {@code sandbox_runner}, written by a query. */
@Entity
@Table(name = "sandbox_runner")
public class SandboxRunnerEntity {

  @Id private Integer id;

  private Instant seenAt;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected SandboxRunnerEntity() {
    this.id = 1;
    this.seenAt = Instant.EPOCH;
    this.createdAt = Instant.EPOCH;
    this.updatedAt = Instant.EPOCH;
    this.createdBy = "";
    this.updatedBy = "";
  }

  public Integer getId() {
    return id;
  }

  public Instant getSeenAt() {
    return seenAt;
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
