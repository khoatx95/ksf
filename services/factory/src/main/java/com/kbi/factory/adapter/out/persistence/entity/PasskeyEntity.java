package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Persistable;

/** A row of {@code passkey}; a removed passkey stays as a row. */
@Entity
@Table(name = "passkey")
public class PasskeyEntity implements Persistable<UUID> {

  @Id private UUID id;

  private String holderSubject;
  private String passkeyName;
  private byte[] credentialId;
  private byte[] publicKey;
  private long signCount;
  private @Nullable Instant lastUsedAt;
  private @Nullable Instant removedAt;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected PasskeyEntity() {
    this(new UUID(0, 0), "", "", new byte[0], new byte[0], 0, Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public PasskeyEntity(
      UUID id,
      String holderSubject,
      String passkeyName,
      byte[] credentialId,
      byte[] publicKey,
      long signCount,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.holderSubject = holderSubject;
    this.passkeyName = passkeyName;
    this.credentialId = credentialId;
    this.publicKey = publicKey;
    this.signCount = signCount;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  @Override
  public UUID getId() {
    return id;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  public String getHolderSubject() {
    return holderSubject;
  }

  public String getPasskeyName() {
    return passkeyName;
  }

  public byte[] getCredentialId() {
    return credentialId;
  }

  public byte[] getPublicKey() {
    return publicKey;
  }

  public long getSignCount() {
    return signCount;
  }

  public @Nullable Instant getLastUsedAt() {
    return lastUsedAt;
  }

  public @Nullable Instant getRemovedAt() {
    return removedAt;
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
