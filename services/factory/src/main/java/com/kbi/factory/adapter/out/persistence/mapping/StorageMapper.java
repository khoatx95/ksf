package com.kbi.factory.adapter.out.persistence.mapping;

import com.kbi.factory.adapter.out.persistence.entity.ArtifactEntity;
import com.kbi.factory.adapter.out.persistence.entity.InputVersionEntity;
import com.kbi.factory.adapter.out.persistence.entity.InputVersionKey;
import com.kbi.factory.domain.model.Artifact;
import com.kbi.factory.domain.model.ArtifactId;
import com.kbi.factory.domain.model.ArtifactKind;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.InputVersion;
import com.kbi.factory.domain.model.ProjectId;
import java.time.Instant;

/** Maps between input versions, artifacts and their rows. */
public final class StorageMapper {

  private StorageMapper() {}

  /** The version of a row. */
  public static InputVersion toVersion(InputVersionEntity row) {
    return version(
        row.getId(), row.getCreatedBy(), row.getCreatedAt(), row.getSha256(), row.getSizeBytes());
  }

  /** The version of a row read without its content. */
  public static InputVersion toVersion(
      InputVersionKey id, String author, Instant submittedAt, String sha256, long sizeBytes) {
    return version(id, author, submittedAt, sha256, sizeBytes);
  }

  /** The artifact of a row. */
  public static Artifact toArtifact(ArtifactEntity row) {
    return new Artifact(
        new ArtifactId(row.getId()),
        new ProjectId(row.getProjectId()),
        ArtifactKind.valueOf(row.getArtifactKind()),
        new ContentDigest(row.getSha256()),
        row.getSizeBytes(),
        row.getCreatedAt(),
        row.getRetention().getSupersededAt(),
        row.getRetention().isNamedByApproval(),
        row.getRetention().getExpiredAt(),
        row.getRetention().getContentDeletedAt(),
        row.getRowVersion());
  }

  /** The row of a new artifact. */
  public static ArtifactEntity toEntity(Artifact artifact, String actor) {
    return new ArtifactEntity(
        artifact.id().value(),
        artifact.projectId().value(),
        artifact.kind().name(),
        artifact.sizeBytes(),
        artifact.digest().value(),
        artifact.expiresAt().orElse(null),
        artifact.storedAt(),
        actor);
  }

  private static InputVersion version(
      InputVersionKey id, String author, Instant submittedAt, String sha256, long sizeBytes) {
    return new InputVersion(
        new ProjectId(id.projectId()),
        id.versionNumber(),
        author,
        submittedAt,
        new ContentDigest(sha256),
        sizeBytes);
  }
}
