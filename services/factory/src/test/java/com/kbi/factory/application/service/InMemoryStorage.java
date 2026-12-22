package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.AppendInputCommand;
import com.kbi.factory.application.model.result.AppendedInput;
import com.kbi.factory.application.model.result.InputContent;
import com.kbi.factory.application.port.out.ArtifactStore;
import com.kbi.factory.application.port.out.ContentStore;
import com.kbi.factory.application.port.out.InputStore;
import com.kbi.factory.application.port.out.StorageMetrics;
import com.kbi.factory.domain.exception.ContentStoreException;
import com.kbi.factory.domain.model.Artifact;
import com.kbi.factory.domain.model.ArtifactId;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.InputVersion;
import com.kbi.factory.domain.model.ProjectId;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntFunction;
import org.jspecify.annotations.Nullable;

/** Test implementations of the storage ports. */
final class InMemoryStorage implements InputStore, ArtifactStore, ContentStore, StorageMetrics {

  final Map<String, Content> contents = new HashMap<>();
  final Map<ArtifactId, Artifact> artifacts = new LinkedHashMap<>();
  final Map<ProjectId, List<InputContent>> inputs = new HashMap<>();
  final List<AuditEvent> events = new ArrayList<>();
  boolean failMetadata;
  boolean failDelete;
  long bytes;

  static ContentDigest sha256(Content content) {
    try {
      return new ContentDigest(
          HexFormat.of()
              .formatHex(MessageDigest.getInstance("SHA-256").digest(content.toByteArray())));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  @Override
  public AppendedInput append(AppendInputCommand input, IntFunction<AuditEvent> audit) {
    List<InputContent> versions =
        inputs.computeIfAbsent(input.projectId(), id -> new ArrayList<>());
    InputVersion version =
        new InputVersion(
            input.projectId(),
            versions.size() + 1,
            input.author(),
            input.submittedAt(),
            input.digest(),
            input.content().size());
    versions.add(new InputContent(version, input.content()));
    AuditEvent event = audit.apply(version.number());
    events.add(event);
    return new AppendedInput(version, event);
  }

  @Override
  public Optional<InputContent> find(ProjectId projectId, int number) {
    return inputs.getOrDefault(projectId, List.of()).stream()
        .filter(input -> input.version().number() == number)
        .findFirst();
  }

  @Override
  public Optional<Artifact> find(ProjectId projectId, ArtifactId artifactId) {
    return Optional.ofNullable(artifacts.get(artifactId))
        .filter(artifact -> artifact.projectId().equals(projectId));
  }

  @Override
  public List<InputVersion> list(ProjectId projectId, int afterNumber, int limit) {
    return inputs.getOrDefault(projectId, List.of()).stream()
        .map(InputContent::version)
        .filter(version -> version.number() > afterNumber)
        .limit(limit)
        .toList();
  }

  @Override
  public void create(Artifact artifact, AuditEvent event) {
    if (failMetadata) {
      throw new IllegalStateException("no database");
    }
    artifacts.put(artifact.id(), artifact);
    events.add(event);
  }

  @Override
  public void update(Artifact artifact, AuditEvent event) {
    artifacts.put(artifact.id(), artifact.withVersion(artifact.version() + 1));
    events.add(event);
  }

  @Override
  public List<Artifact> findDueForDeletion(Instant now, int limit) {
    return artifacts.values().stream()
        .filter(artifact -> artifact.contentDeletedAt() == null && artifact.isExpired(now))
        .limit(limit)
        .toList();
  }

  @Override
  public boolean claimExpired(ArtifactId artifactId, Instant now) {
    Artifact found = artifacts.get(artifactId);
    if (found == null || found.contentDeletedAt() != null || !found.isExpired(now)) {
      return false;
    }
    artifacts.put(artifactId, marked(found, now, null));
    return true;
  }

  @Override
  public boolean recordContentDeleted(ArtifactId artifactId, Instant now, AuditEvent event) {
    Artifact found = Objects.requireNonNull(artifacts.get(artifactId));
    artifacts.put(artifactId, marked(found, found.expiredAt(), now));
    events.add(event);
    return true;
  }

  @Override
  public void put(String key, Content content) {
    contents.put(key, content);
  }

  @Override
  public Optional<Content> get(String key) {
    return Optional.ofNullable(contents.get(key));
  }

  @Override
  public void delete(String key) {
    if (failDelete) {
      throw new ContentStoreException(new IllegalStateException("down"));
    }
    contents.remove(key);
  }

  @Override
  public void inputVersionStored() {
    // Counted by the integration tests.
  }

  @Override
  public void artifactStored(long size) {
    bytes += size;
  }

  private static Artifact marked(
      Artifact artifact, @Nullable Instant expired, @Nullable Instant deleted) {
    return new Artifact(
        artifact.id(),
        artifact.projectId(),
        artifact.kind(),
        artifact.digest(),
        artifact.sizeBytes(),
        artifact.storedAt(),
        artifact.supersededAt(),
        artifact.namedByApproval(),
        expired,
        deleted,
        artifact.version() + 1);
  }
}
