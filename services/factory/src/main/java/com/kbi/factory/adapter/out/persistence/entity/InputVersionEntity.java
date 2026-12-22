package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code input_version}; inserted once, never changed. */
@Entity
@Table(name = "input_version")
@Immutable
public class InputVersionEntity implements Persistable<InputVersionKey> {

  @EmbeddedId private InputVersionKey id;

  @Column(name = "input_bytes")
  private byte[] content;

  private long sizeBytes;
  private String sha256;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected InputVersionEntity() {
    this(new InputVersionKey(new UUID(0, 0), 0), new byte[0], "", Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public InputVersionEntity(
      InputVersionKey id, byte[] content, String sha256, Instant createdAt, String actor) {
    this.id = id;
    this.content = content.clone();
    this.sizeBytes = content.length;
    this.sha256 = sha256;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  @Override
  public InputVersionKey getId() {
    return id;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  /** A copy of the stored bytes. */
  public byte[] getContent() {
    return content.clone();
  }

  public long getSizeBytes() {
    return sizeBytes;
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
