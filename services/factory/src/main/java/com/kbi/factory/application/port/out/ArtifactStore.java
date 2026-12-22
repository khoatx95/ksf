package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.Artifact;
import com.kbi.factory.domain.model.ArtifactId;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.ProjectId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Stores the metadata of artifacts. A change is written with its audit event, or not at all. */
public interface ArtifactStore {

  /** Saves a new artifact. */
  void create(Artifact artifact, AuditEvent event);

  /** The artifact, only when it belongs to the project. */
  Optional<Artifact> find(ProjectId projectId, ArtifactId artifactId);

  /**
   * Saves a change of retention to an artifact read at {@code artifact.version()}; fails with a
   * concurrent change error when the stored artifact has another version.
   */
  void update(Artifact artifact, AuditEvent event);

  /** At most {@code limit} artifacts that expired by {@code now} and still have content. */
  List<Artifact> findDueForDeletion(Instant now, int limit);

  /** Marks the artifact expired, if it still is due; from then on no change keeps its content. */
  boolean claimExpired(ArtifactId artifactId, Instant now);

  /** Records that the content is gone; false when that was already recorded. */
  boolean recordContentDeleted(ArtifactId artifactId, Instant now, AuditEvent event);
}
