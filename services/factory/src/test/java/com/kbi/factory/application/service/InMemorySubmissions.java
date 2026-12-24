package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.NewSubmissionCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.application.port.out.SubmissionStore;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.DesignRevision;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.IntFunction;

/** Submissions in memory, for the tests of the services. */
final class InMemorySubmissions implements SubmissionStore, SubmissionReader {

  final Map<UUID, SubmissionRecord> requests = new HashMap<>();
  final List<String> specs = new ArrayList<>();
  final List<RunChangeCommand> changes = new ArrayList<>();
  final List<AuditEvent> events = new ArrayList<>();
  int latestSpec;

  @Override
  public Optional<SubmissionRecord> findRequest(ProjectId projectId, UUID requestId) {
    return Optional.ofNullable(requests.get(requestId));
  }

  @Override
  public SubmissionRecord appendSpec(
      NewSubmissionCommand submission, Run run, Content spec, IntFunction<AuditEvent> audit) {
    specs.add(new String(spec.toByteArray(), StandardCharsets.UTF_8));
    latestSpec = specs.size();
    events.add(audit.apply(latestSpec));
    SubmissionRecord stored = submission.request().stored(latestSpec);
    requests.put(stored.requestId(), stored);
    return stored;
  }

  @Override
  public SubmissionRecord appendDesign(
      NewSubmissionCommand submission,
      DesignDocument design,
      int specVersion,
      IntFunction<RunChangeCommand> change) {
    changes.add(change.apply(changes.size() + 1));
    SubmissionRecord stored = submission.request().stored(changes.size());
    requests.put(stored.requestId(), stored);
    return stored;
  }

  @Override
  public OptionalInt latestSpec(RunId runId) {
    return latestSpec == 0 ? OptionalInt.empty() : OptionalInt.of(latestSpec);
  }

  @Override
  public OptionalInt latestDesign(RunId runId) {
    return OptionalInt.empty();
  }

  @Override
  public Optional<DesignRevision> findDesign(ProjectId projectId, int version) {
    return Optional.empty();
  }

  @Override
  public Optional<String> findSpec(ProjectId projectId, int version) {
    return specs.size() < version ? Optional.empty() : Optional.of(specs.get(version - 1));
  }

  @Override
  public List<String> designFiles(ProjectId projectId, int version) {
    return List.of();
  }

  @Override
  public Optional<String> findDesignFile(ProjectId projectId, int version, String path) {
    return Optional.empty();
  }
}
