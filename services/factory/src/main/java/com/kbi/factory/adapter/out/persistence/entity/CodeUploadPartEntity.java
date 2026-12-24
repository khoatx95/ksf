package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code code_upload_part}; inserted once, never changed. */
@Entity
@Table(name = "code_upload_part")
@Immutable
public class CodeUploadPartEntity implements Persistable<CodeUploadPartKey> {

  @EmbeddedId private CodeUploadPartKey id;
  private String partText;
  private int byteCount;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected CodeUploadPartEntity() {
    this(new CodeUploadPartKey(new UUID(0, 0), 0), "", 0, Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public CodeUploadPartEntity(
      CodeUploadPartKey id, String partText, int byteCount, Instant createdAt, String actor) {
    this.id = id;
    this.partText = partText;
    this.byteCount = byteCount;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  @Override
  public CodeUploadPartKey getId() {
    return id;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  public String getPartText() {
    return partText;
  }

  public int getByteCount() {
    return byteCount;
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
