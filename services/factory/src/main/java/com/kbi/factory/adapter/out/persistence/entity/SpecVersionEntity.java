package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code spec_version}; inserted once, never changed. */
@Entity
@Table(name = "spec_version")
@Immutable
public class SpecVersionEntity implements Persistable<VersionKey> {

  @EmbeddedId private VersionKey id;

  private UUID runId;

  private byte[] specBytes;

  private String sha256;

  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected SpecVersionEntity() {
    this(new VersionKey(new UUID(0, 0), 0), new UUID(0, 0), new byte[0], "", Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public SpecVersionEntity(
      VersionKey id, UUID runId, byte[] specBytes, String sha256, Instant createdAt, String actor) {
    this.id = id;
    this.runId = runId;
    this.specBytes = specBytes.clone();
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

  public byte[] getSpecBytes() {
    return specBytes.clone();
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
