package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code design_file}; inserted once, never changed. */
@Entity
@Table(name = "design_file")
@Immutable
public class DesignFileEntity implements Persistable<DesignFileKey> {

  @EmbeddedId private DesignFileKey id;

  private byte[] fileBytes;

  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected DesignFileEntity() {
    this(new DesignFileKey(new UUID(0, 0), 0, ""), new byte[0], Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public DesignFileEntity(DesignFileKey id, byte[] fileBytes, Instant createdAt, String actor) {
    this.id = id;
    this.fileBytes = fileBytes.clone();
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  @Override
  public DesignFileKey getId() {
    return id;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  public byte[] getFileBytes() {
    return fileBytes.clone();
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
