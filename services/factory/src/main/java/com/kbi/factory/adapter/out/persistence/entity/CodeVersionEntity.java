package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code code_version}; inserted once, never changed. */
@Entity
@Table(name = "code_version")
@Immutable
public class CodeVersionEntity implements Persistable<VersionKey> {

  @EmbeddedId private VersionKey id;
  private UUID runId;
  private int baseVersion;
  private String treeSha256;
  private String libraries;
  private String rules;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected CodeVersionEntity() {
    this(new VersionKey(new UUID(0, 0), 0), new UUID(0, 0), 0, "", "", "", Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public CodeVersionEntity(
      VersionKey id,
      UUID runId,
      int baseVersion,
      String treeSha256,
      String libraries,
      String rules,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.runId = runId;
    this.baseVersion = baseVersion;
    this.treeSha256 = treeSha256;
    this.libraries = libraries;
    this.rules = rules;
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

  public int getBaseVersion() {
    return baseVersion;
  }

  public String getTreeSha256() {
    return treeSha256;
  }

  public String getLibraries() {
    return libraries;
  }

  public String getRules() {
    return rules;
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
