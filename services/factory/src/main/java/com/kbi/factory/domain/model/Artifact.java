package com.kbi.factory.domain.model;

import com.kbi.factory.domain.exception.ContentExpiredException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A large file of a project. Its metadata is kept for good; its content expires (PRD-002 NFR-003,
 * DEC-017): a build log 90 days after it was stored, code 90 days after it was superseded, or 365
 * days when an approval names it. Code that is not superseded does not expire.
 *
 * @param expiredAt when the deletion of the expired content started, if it has
 * @param contentDeletedAt when the content was gone, if it is
 * @param version detects concurrent changes
 */
public record Artifact(
    ArtifactId id,
    ProjectId projectId,
    ArtifactKind kind,
    ContentDigest digest,
    long sizeBytes,
    Instant storedAt,
    @Nullable Instant supersededAt,
    boolean namedByApproval,
    @Nullable Instant expiredAt,
    @Nullable Instant contentDeletedAt,
    long version) {

  /** How long a build log is kept after it is stored. */
  public static final Duration BUILD_LOG_RETENTION = Duration.ofDays(90);

  /** How long superseded code is kept when no approval names it. */
  public static final Duration SUPERSEDED_CODE_RETENTION = Duration.ofDays(90);

  /** How long superseded code is kept when an approval names it, as long as audit events. */
  public static final Duration APPROVED_CODE_RETENTION = Duration.ofDays(365);

  /** A new artifact with its content in place. */
  public static Artifact stored(
      ArtifactId id,
      ProjectId projectId,
      ArtifactKind kind,
      ContentDigest digest,
      long sizeBytes,
      Instant at) {
    return new Artifact(id, projectId, kind, digest, sizeBytes, at, null, false, null, null, 0);
  }

  /** The key of the content in object storage, scoped by project (FR-003). */
  public String storageKey() {
    return "projects/" + projectId.value() + "/artifacts/" + id.value();
  }

  /** When the content expires; empty while it does not. */
  public Optional<Instant> expiresAt() {
    if (kind == ArtifactKind.BUILD_LOG) {
      return Optional.of(storedAt.plus(BUILD_LOG_RETENTION));
    }
    Instant superseded = supersededAt;
    if (superseded == null) {
      return Optional.empty();
    }
    return Optional.of(
        superseded.plus(namedByApproval ? APPROVED_CODE_RETENTION : SUPERSEDED_CODE_RETENTION));
  }

  /** Whether the content may no longer be read, deleted already or not. */
  public boolean isExpired(Instant now) {
    return expiredAt != null || expiresAt().filter(end -> !end.isAfter(now)).isPresent();
  }

  /** This code replaced by a later one; superseding again changes nothing. */
  public Artifact supersede(Instant now) {
    requireCode();
    if (supersededAt != null) {
      return this;
    }
    return changed(now, namedByApproval);
  }

  /** This code named by an approval; naming it again changes nothing. */
  public Artifact nameByApproval(Instant now) {
    requireCode();
    if (isExpired(now)) {
      throw new ContentExpiredException();
    }
    if (namedByApproval) {
      return this;
    }
    return changed(supersededAt, true);
  }

  /** This artifact at another version. */
  public Artifact withVersion(long next) {
    return new Artifact(
        id,
        projectId,
        kind,
        digest,
        sizeBytes,
        storedAt,
        supersededAt,
        namedByApproval,
        expiredAt,
        contentDeletedAt,
        next);
  }

  private Artifact changed(@Nullable Instant superseded, boolean approved) {
    return new Artifact(
        id,
        projectId,
        kind,
        digest,
        sizeBytes,
        storedAt,
        superseded,
        approved,
        expiredAt,
        contentDeletedAt,
        version);
  }

  private void requireCode() {
    if (kind != ArtifactKind.CODE) {
      throw new IllegalStateException("Only code is superseded or named by an approval");
    }
  }
}
