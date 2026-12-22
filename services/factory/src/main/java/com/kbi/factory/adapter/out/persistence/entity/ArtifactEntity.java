package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Persistable;

/** A row of {@code artifact}. Changes go through the queries of its repository. */
@Entity
@Table(name = "artifact")
public class ArtifactEntity implements Persistable<UUID> {

  @Id private UUID id;
  private UUID projectId;
  private String artifactKind;
  private long sizeBytes;
  private String sha256;
  @Embedded private ArtifactRetention retention;
  private long rowVersion;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;
  @Transient private boolean fresh;

  /** For JPA, which fills the fields after construction. */
  protected ArtifactEntity() {
    this(new UUID(0, 0), new UUID(0, 0), "", 0, "", null, Instant.EPOCH, "");
    this.fresh = false;
  }

  /** A row to insert. */
  public ArtifactEntity(
      UUID id,
      UUID projectId,
      String artifactKind,
      long sizeBytes,
      String sha256,
      @Nullable Instant expiresAt,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.projectId = projectId;
    this.artifactKind = artifactKind;
    this.sizeBytes = sizeBytes;
    this.sha256 = sha256;
    this.retention = new ArtifactRetention(expiresAt);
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

  public UUID getProjectId() {
    return projectId;
  }

  public String getArtifactKind() {
    return artifactKind;
  }

  public long getSizeBytes() {
    return sizeBytes;
  }

  public String getSha256() {
    return sha256;
  }

  public ArtifactRetention getRetention() {
    return retention;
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
