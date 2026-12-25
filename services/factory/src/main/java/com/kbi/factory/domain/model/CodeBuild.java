package com.kbi.factory.domain.model;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One attempt to build a code version in the sandbox. A version is built again only after an
 * outage.
 */
public record CodeBuild(
    UUID id,
    ProjectId projectId,
    RunId runId,
    int codeVersion,
    BuildStatus status,
    BuildTimes times,
    @Nullable BuildResult result) {

  /** A new attempt that waits for the runner from {@code availableAt}. */
  public static CodeBuild queued(Run run, int codeVersion, Instant availableAt) {
    return new CodeBuild(
        UUID.randomUUID(),
        run.projectId(),
        run.id(),
        codeVersion,
        BuildStatus.QUEUED,
        BuildTimes.queuedFor(availableAt),
        null);
  }
}
