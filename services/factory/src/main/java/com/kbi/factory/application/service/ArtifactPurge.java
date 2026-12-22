package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.PurgeResult;
import com.kbi.factory.application.service.ports.ArtifactPorts;
import com.kbi.factory.domain.exception.ContentStoreException;
import com.kbi.factory.domain.model.Artifact;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Deletes expired content in three steps, so no transaction waits for object storage: claim the
 * artifact, delete its content, record the deletion. A run that stops in between is finished by the
 * next one.
 */
final class ArtifactPurge {

  /** The actor of a deletion that no person asked for. */
  static final String ACTOR = "system:retention";

  private static final int BATCH = 100;

  private final ArtifactPorts ports;
  private final AuditTrail audit;

  ArtifactPurge(ArtifactPorts ports, AuditTrail audit) {
    this.ports = ports;
    this.audit = audit;
  }

  PurgeResult run() {
    List<String> failures = new ArrayList<>();
    int deleted = 0;
    boolean more = true;
    while (more) {
      List<Artifact> due = ports.artifacts().findDueForDeletion(audit.now(), BATCH);
      int before = deleted;
      for (Artifact artifact : due) {
        try {
          deleted += delete(artifact) ? 1 : 0;
        } catch (ContentStoreException e) {
          failures.add(artifact.id().value() + ": " + e.getMessage() + " (" + e.getCause() + ")");
        }
      }
      // A batch in which nothing could be deleted would come back unchanged.
      more = due.size() == BATCH && deleted > before;
    }
    return new PurgeResult(deleted, failures);
  }

  /** Whether this run is the one that recorded the deletion. */
  private boolean delete(Artifact artifact) {
    Instant now = audit.now();
    if (!ports.artifacts().claimExpired(artifact.id(), now)) {
      return false;
    }
    ports.contents().delete(artifact.storageKey());
    AuditEvent event =
        audit.event(
            ACTOR,
            artifact.projectId(),
            AuditAction.ARTIFACT_CONTENT_DELETED,
            ArtifactService.target(artifact),
            now);
    boolean recorded = ports.artifacts().recordContentDeleted(artifact.id(), now, event);
    if (recorded) {
      audit.published(event);
    }
    return recorded;
  }
}
