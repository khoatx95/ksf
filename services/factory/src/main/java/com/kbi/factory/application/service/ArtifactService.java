package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.StoreArtifactCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.ArtifactContent;
import com.kbi.factory.application.model.result.PurgeResult;
import com.kbi.factory.application.port.in.NameArtifactByApprovalUseCase;
import com.kbi.factory.application.port.in.PurgeExpiredArtifactsUseCase;
import com.kbi.factory.application.port.in.ReadArtifactUseCase;
import com.kbi.factory.application.port.in.StoreArtifactUseCase;
import com.kbi.factory.application.port.in.SupersedeArtifactUseCase;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.ArtifactPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.domain.exception.ArtifactNotFoundException;
import com.kbi.factory.domain.exception.ContentExpiredException;
import com.kbi.factory.domain.exception.ContentIntegrityException;
import com.kbi.factory.domain.exception.ContentTooLargeException;
import com.kbi.factory.domain.model.Artifact;
import com.kbi.factory.domain.model.ArtifactId;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ProjectId;
import java.time.Instant;

/** The artifact use cases of a project (PRD-002 FR-003, FR-004, FR-006). */
public final class ArtifactService
    implements StoreArtifactUseCase,
        ReadArtifactUseCase,
        SupersedeArtifactUseCase,
        NameArtifactByApprovalUseCase,
        PurgeExpiredArtifactsUseCase {

  private final ArtifactPorts ports;
  private final ProjectAccess access;
  private final AuditTrail audit;
  private final ArtifactPurge purge;
  private final long maxBytes;

  /** Wires the use cases to their ports; {@code maxBytes} is the largest artifact accepted. */
  public ArtifactService(
      ArtifactPorts ports, AccessPorts accessPorts, AuditPorts auditPorts, long maxBytes) {
    this.ports = ports;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.audit = new AuditTrail(auditPorts);
    this.purge = new ArtifactPurge(ports, this.audit);
    this.maxBytes = maxBytes;
  }

  @Override
  public Artifact store(Caller caller, StoreArtifactCommand command) {
    access.requireMember(caller, command.projectId());
    Content content = command.content();
    if (content.size() > maxBytes) {
      throw new ContentTooLargeException();
    }
    Instant now = audit.now();
    Artifact artifact =
        Artifact.stored(
            ArtifactId.random(),
            command.projectId(),
            command.kind(),
            ports.digester().digest(content),
            content.size(),
            now);
    AuditEvent event = event(caller, artifact, AuditAction.ARTIFACT_STORED, now);
    // The content goes first: metadata never names content that was not stored.
    ports.contents().put(artifact.storageKey(), content);
    boolean saved = false;
    try {
      ports.artifacts().create(artifact, event);
      saved = true;
    } finally {
      if (!saved) {
        ports.contents().delete(artifact.storageKey());
      }
    }
    audit.published(event);
    ports.metrics().artifactStored(artifact.sizeBytes());
    return artifact;
  }

  @Override
  public ArtifactContent read(Caller caller, ProjectId projectId, ArtifactId artifactId) {
    Artifact artifact = require(caller, projectId, artifactId);
    if (artifact.isExpired(audit.now())) {
      throw new ContentExpiredException();
    }
    Content content =
        ports
            .contents()
            .get(artifact.storageKey())
            .filter(found -> ports.digester().digest(found).equals(artifact.digest()))
            .orElseThrow(ContentIntegrityException::new);
    return new ArtifactContent(artifact, content);
  }

  @Override
  public Artifact supersede(Caller caller, ProjectId projectId, ArtifactId artifactId) {
    Artifact current = require(caller, projectId, artifactId);
    Instant now = audit.now();
    return save(caller, current, current.supersede(now), AuditAction.ARTIFACT_SUPERSEDED, now);
  }

  @Override
  public Artifact nameByApproval(Caller caller, ProjectId projectId, ArtifactId artifactId) {
    Artifact current = require(caller, projectId, artifactId);
    Instant now = audit.now();
    return save(
        caller, current, current.nameByApproval(now), AuditAction.ARTIFACT_NAMED_BY_APPROVAL, now);
  }

  @Override
  public PurgeResult purgeExpired() {
    return purge.run();
  }

  static String target(Artifact artifact) {
    return "artifact/" + artifact.id().value();
  }

  private Artifact require(Caller caller, ProjectId projectId, ArtifactId artifactId) {
    access.requireMember(caller, projectId);
    return ports
        .artifacts()
        .find(projectId, artifactId)
        .orElseThrow(ArtifactNotFoundException::new);
  }

  /** A request that changes nothing records nothing. */
  private Artifact save(
      Caller caller, Artifact current, Artifact changed, AuditAction action, Instant now) {
    if (changed.equals(current)) {
      return current;
    }
    AuditEvent event = event(caller, current, action, now);
    ports.artifacts().update(changed, event);
    audit.published(event);
    return changed.withVersion(current.version() + 1);
  }

  private AuditEvent event(Caller caller, Artifact artifact, AuditAction action, Instant at) {
    return audit.event(caller.subject(), artifact.projectId(), action, target(artifact), at);
  }
}
