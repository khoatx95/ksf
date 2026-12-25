package com.kbi.factory.support;

import com.kbi.factory.application.model.command.CodeRecordCommand;
import com.kbi.factory.application.model.command.NewCodeVersionCommand;
import com.kbi.factory.application.model.command.NewSubmissionCommand;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.application.port.out.BuildMetrics;
import com.kbi.factory.application.port.out.BuildQueue;
import com.kbi.factory.application.port.out.BuildStore;
import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.domain.model.BuildResult;
import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.BuildTimes;
import com.kbi.factory.domain.model.ClearedAlarm;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.CodeVersion;
import com.kbi.factory.domain.model.FileChange;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.Scaffold;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntFunction;
import org.jspecify.annotations.Nullable;

/** The ports of the build step in memory: one run whose latest code version is {@code version}. */
public final class InMemoryBuilds
    implements BuildStore, BuildQueue, CodeStore, ScaffoldStore, BuildMetrics {

  /** The run's latest code version. */
  public int version = 1;

  /** Outages that the metrics counted. */
  public int outagesCounted;

  /** Reviews that were stored with a finished build, by build. */
  public final Map<UUID, CodeReview> reviews = new HashMap<>();

  /** The alarms that people cleared. */
  public final List<ClearedAlarm> cleared = new ArrayList<>();

  private final List<CodeBuild> builds = new ArrayList<>();
  private @Nullable Instant seen;

  /** Every build, in the order they were queued. */
  public List<CodeBuild> all() {
    return List.copyOf(builds);
  }

  /** The build queued last. */
  public CodeBuild latest() {
    return builds.get(builds.size() - 1);
  }

  @Override
  public Optional<CodeBuild> latest(RunId runId) {
    return builds.isEmpty() ? Optional.empty() : Optional.of(latest());
  }

  @Override
  public int outages(RunId runId, int codeVersion) {
    return (int)
        builds.stream()
            .filter(build -> build.codeVersion() == codeVersion)
            .filter(build -> build.status() == BuildStatus.OUTAGE)
            .count();
  }

  @Override
  public Optional<CodeReview> review(UUID buildId) {
    return Optional.ofNullable(reviews.get(buildId));
  }

  @Override
  public Optional<CodeReview> latestReview(RunId runId) {
    return builds.isEmpty() ? Optional.empty() : review(latest().id());
  }

  @Override
  public List<ClearedAlarm> clearedAlarms(RunId runId) {
    return List.copyOf(cleared);
  }

  @Override
  public int currentVersion(RunId runId) {
    return version;
  }

  @Override
  public void add(CodeBuild build) {
    builds.add(build);
  }

  @Override
  public Optional<Instant> runnerSeen() {
    return Optional.ofNullable(seen);
  }

  @Override
  public void seen(List<UUID> holding, Instant at) {
    seen = at;
    holding.forEach(id ->
        find(id)
            .ifPresent(build ->
                replace(
                    build,
                    build.status(),
                    new BuildTimes(build.times().availableAt(), build.times().claimedAt(), at),
                    null)));
  }

  @Override
  public Optional<CodeBuild> claimNext(Instant now) {
    Optional<CodeBuild> due =
        builds.stream()
            .filter(build -> build.status() == BuildStatus.QUEUED)
            .filter(build -> !build.times().availableAt().isAfter(now))
            .findFirst();
    return due.map(build ->
        replace(
            build,
            BuildStatus.CLAIMED,
            new BuildTimes(build.times().availableAt(), now, now),
            null));
  }

  @Override
  public Optional<CodeBuild> find(UUID buildId) {
    return builds.stream().filter(build -> build.id().equals(buildId)).findFirst();
  }

  @Override
  public Optional<CodeVersion> find(ProjectId projectId, int number) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Optional<Scaffold> find(ProjectId projectId, RunId runId) {
    throw new UnsupportedOperationException();
  }

  @Override
  public boolean finish(UUID buildId, BuildResult result, @Nullable CodeReview review, Instant at) {
    Optional<CodeBuild> open = find(buildId).filter(build -> build.status().isOpen());
    open.ifPresent(build -> replace(build, result.status(), build.times(), result));
    if (open.isPresent() && review != null) {
      reviews.put(buildId, review);
    }
    return open.isPresent();
  }

  private CodeBuild replace(
      CodeBuild build, BuildStatus status, BuildTimes times, @Nullable BuildResult result) {
    CodeBuild changed =
        new CodeBuild(
            build.id(),
            build.projectId(),
            build.runId(),
            build.codeVersion(),
            status,
            times,
            result);
    builds.set(builds.indexOf(build), changed);
    return changed;
  }

  @Override
  public void built(BuildStatus status, Duration took) {}

  @Override
  public void reviewed(CodeReview review) {}

  @Override
  public void outage() {
    outagesCounted++;
  }

  @Override
  public int latestVersion(RunId runId) {
    return version;
  }

  @Override
  public List<FileChange> changes(RunId runId) {
    throw new UnsupportedOperationException();
  }

  @Override
  public List<FileChange> testChanges(RunId runId, int upToVersion) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Optional<FileChange> latestChange(RunId runId, int upToVersion, String path) {
    throw new UnsupportedOperationException();
  }

  @Override
  public SubmissionRecord append(
      NewSubmissionCommand submission,
      Run run,
      NewCodeVersionCommand code,
      IntFunction<CodeRecordCommand> written) {
    throw new UnsupportedOperationException();
  }

  @Override
  public boolean save(ProjectId projectId, RunId runId, Scaffold scaffold, Instant at) {
    throw new UnsupportedOperationException();
  }

  @Override
  public boolean exists(RunId runId) {
    throw new UnsupportedOperationException();
  }
}
