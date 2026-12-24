package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code scaffold_file}; inserted once, never changed. */
@Entity
@Table(name = "scaffold_file")
@Immutable
public class ScaffoldFileEntity implements Persistable<ScaffoldFileKey> {

  @EmbeddedId private ScaffoldFileKey id;

  private String fileText;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected ScaffoldFileEntity() {
    this(new ScaffoldFileKey(new UUID(0, 0), ""), "", Instant.EPOCH);
  }

  /** A new row to insert. */
  public ScaffoldFileEntity(ScaffoldFileKey id, String fileText, Instant createdAt) {
    this.id = id;
    this.fileText = fileText;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = "system:orchestrator";
    this.updatedBy = "system:orchestrator";
  }

  @Override
  public ScaffoldFileKey getId() {
    return id;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  public String getFileText() {
    return fileText;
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
