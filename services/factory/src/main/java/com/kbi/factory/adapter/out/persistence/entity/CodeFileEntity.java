package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Persistable;

/** A row of {@code code_file}; inserted once, never changed. */
@Entity
@Table(name = "code_file")
@Immutable
public class CodeFileEntity implements Persistable<CodeFileKey> {

  @EmbeddedId private CodeFileKey id;
  private UUID runId;
  private @Nullable String fileText;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected CodeFileEntity() {
    this(new CodeFileKey(new UUID(0, 0), 0, ""), new UUID(0, 0), null, Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public CodeFileEntity(
      CodeFileKey id, UUID runId, @Nullable String fileText, Instant createdAt, String actor) {
    this.id = id;
    this.runId = runId;
    this.fileText = fileText;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  @Override
  public CodeFileKey getId() {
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

  public @Nullable String getFileText() {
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
