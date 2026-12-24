package com.kbi.factory.application.service;

import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.Scaffold;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Scaffolds in memory; the first one of a run stays. */
final class InMemoryScaffolds implements ScaffoldStore {

  private final Map<RunId, Scaffold> byRun = new HashMap<>();

  @Override
  public boolean save(ProjectId projectId, RunId runId, Scaffold scaffold, Instant at) {
    return byRun.putIfAbsent(runId, scaffold) == null;
  }

  @Override
  public Optional<Scaffold> find(ProjectId projectId, RunId runId) {
    return Optional.ofNullable(byRun.get(runId));
  }

  @Override
  public boolean exists(RunId runId) {
    return byRun.containsKey(runId);
  }
}
