package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code design_version}; inserted once, never changed. */
@Entity
@Table(name = "design_version")
@Immutable
public class DesignVersionEntity implements Persistable<VersionKey> {

  @EmbeddedId private VersionKey id;

  private UUID runId;

  private int specVersionNumber;

  private String sha256;

  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected DesignVersionEntity() {
    this(new VersionKey(new UUID(0, 0), 0), new UUID(0, 0), 0, "", Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public DesignVersionEntity(
      VersionKey id,
      UUID runId,
      int specVersionNumber,
      String sha256,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.runId = runId;
    this.specVersionNumber = specVersionNumber;
    this.sha256 = sha256;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  @Override
  public VersionKey getId() {
    return id;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  public UUID getRunId() {
    return runId;
  }

  public int getSpecVersionNumber() {
    return specVersionNumber;
  }

  public String getSha256() {
    return sha256;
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
