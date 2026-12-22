package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** The retention columns of {@code artifact}, the only ones that change after the insert. */
@Embeddable
public class ArtifactRetention {

  private @Nullable Instant supersededAt;
  private boolean namedByApproval;
  private @Nullable Instant expiresAt;
  private @Nullable Instant expiredAt;
  private @Nullable Instant contentDeletedAt;

  /** For JPA, which fills the fields after construction. */
  protected ArtifactRetention() {}

  /** The retention of a new artifact, which expires then or never. */
  public ArtifactRetention(@Nullable Instant expiresAt) {
    this.expiresAt = expiresAt;
  }

  public @Nullable Instant getSupersededAt() {
    return supersededAt;
  }

  public boolean isNamedByApproval() {
    return namedByApproval;
  }

  public @Nullable Instant getExpiresAt() {
    return expiresAt;
  }

  public @Nullable Instant getExpiredAt() {
    return expiredAt;
  }

  public @Nullable Instant getContentDeletedAt() {
    return contentDeletedAt;
  }
}
