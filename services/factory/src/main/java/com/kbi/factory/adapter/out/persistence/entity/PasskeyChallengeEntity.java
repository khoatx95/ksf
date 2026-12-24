package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Persistable;

/** A row of {@code passkey_challenge}; deleted when it is used. */
@Entity
@Table(name = "passkey_challenge")
@Immutable
public class PasskeyChallengeEntity implements Persistable<UUID> {

  @Id private UUID id;

  private String holderSubject;
  private byte[] challengeBytes;
  private @Nullable UUID runId;
  private @Nullable String decision;
  private @Nullable String digestSha256;
  private Instant expiresAt;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected PasskeyChallengeEntity() {
    this(new UUID(0, 0), "", new byte[0], null, null, null, Instant.EPOCH, Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public PasskeyChallengeEntity(
      UUID id,
      String holderSubject,
      byte[] challengeBytes,
      @Nullable UUID runId,
      @Nullable String decision,
      @Nullable String digestSha256,
      Instant expiresAt,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.holderSubject = holderSubject;
    this.challengeBytes = challengeBytes;
    this.runId = runId;
    this.decision = decision;
    this.digestSha256 = digestSha256;
    this.expiresAt = expiresAt;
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

  public byte[] getChallengeBytes() {
    return challengeBytes;
  }

  public @Nullable UUID getRunId() {
    return runId;
  }

  public @Nullable String getDecision() {
    return decision;
  }

  public @Nullable String getDigestSha256() {
    return digestSha256;
  }

  public Instant getExpiresAt() {
    return expiresAt;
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
