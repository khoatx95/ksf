package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.mapping.ProjectMapper;
import com.kbi.factory.adapter.out.persistence.mapping.StorageMapper;
import com.kbi.factory.adapter.out.persistence.repository.ArtifactRepository;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.application.port.out.ArtifactStore;
import com.kbi.factory.domain.exception.ConcurrentArtifactChangeException;
import com.kbi.factory.domain.model.Artifact;
import com.kbi.factory.domain.model.ArtifactId;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.ProjectId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** Stores artifact metadata in PostgreSQL; a change and its audit event share one transaction. */
public final class ArtifactStoreAdapter implements ArtifactStore {

  /** Who claims expired content: the service itself. */
  private static final String ACTOR = "system:retention";

  private final ArtifactRepository artifacts;
  private final AuditEventRepository events;
  private final TransactionOperations transactions;

  /** Stores metadata with its audit events in one transaction. */
  public ArtifactStoreAdapter(
      ArtifactRepository artifacts,
      AuditEventRepository events,
      TransactionOperations transactions) {
    this.artifacts = artifacts;
    this.events = events;
    this.transactions = transactions;
  }

  @Override
  public void create(Artifact artifact, AuditEvent event) {
    transactions.executeWithoutResult(status -> {
      artifacts.save(StorageMapper.toEntity(artifact, event.actor()));
      events.save(ProjectMapper.toEntity(event));
    });
  }

  @Override
  public Optional<Artifact> find(ProjectId projectId, ArtifactId artifactId) {
    return artifacts
        .findByIdAndProjectId(artifactId.value(), projectId.value())
        .map(StorageMapper::toArtifact);
  }

  @Override
  public void update(Artifact artifact, AuditEvent event) {
    transactions.executeWithoutResult(status -> {
      int changed =
          artifacts.updateIfUnchanged(
              artifact.id().value(),
              artifact.version(),
              artifact.supersededAt(),
              artifact.namedByApproval(),
              artifact.expiresAt().orElse(null),
              event.occurredAt(),
              event.actor());
      if (changed == 0) {
        throw new ConcurrentArtifactChangeException();
      }
      events.save(ProjectMapper.toEntity(event));
    });
  }

  @Override
  public List<Artifact> findDueForDeletion(Instant now, int limit) {
    return artifacts.findDue(now, Limit.of(limit)).stream().map(StorageMapper::toArtifact).toList();
  }

  @Override
  public boolean claimExpired(ArtifactId artifactId, Instant now) {
    return Boolean.TRUE.equals(
        transactions.execute(
            status -> artifacts.claimExpired(artifactId.value(), now, ACTOR) == 1));
  }

  @Override
  public boolean recordContentDeleted(ArtifactId artifactId, Instant now, AuditEvent event) {
    return Boolean.TRUE.equals(
        transactions.execute(status -> {
          if (artifacts.recordContentDeleted(artifactId.value(), now, event.actor()) == 0) {
            return false;
          }
          events.save(ProjectMapper.toEntity(event));
          return true;
        }));
  }
}
