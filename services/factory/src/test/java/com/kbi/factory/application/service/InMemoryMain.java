package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.NewCodeVersionCommand;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.MainSnapshot;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntFunction;

/** The kept states of {@code main} of one run, in memory. */
final class InMemoryMain implements MainStore {

  final List<Kept> kept = new ArrayList<>();
  final List<NewCodeVersionCommand> reapplied = new ArrayList<>();
  final List<AuditEvent> events = new ArrayList<>();
  int reappliedNumber;

  @Override
  public Optional<MainSnapshot> latest(ProjectId projectId, RunId runId) {
    return kept.isEmpty() ? Optional.empty() : Optional.of(kept.getLast().main());
  }

  @Override
  public Optional<MainSnapshot> atScaffold(ProjectId projectId, RunId runId) {
    return kept.reversed().stream().filter(Kept::scaffolding).map(Kept::main).findFirst();
  }

  @Override
  public int reappliedVersion(RunId runId) {
    return reappliedNumber;
  }

  @Override
  public void keep(Run run, MainSnapshot main, boolean scaffolding, Instant at) {
    kept.add(new Kept(main, scaffolding));
  }

  @Override
  public int reapply(
      Run run,
      MainSnapshot main,
      NewCodeVersionCommand version,
      Instant at,
      IntFunction<AuditEvent> event) {
    reapplied.add(version);
    reappliedNumber = version.baseVersion() + 1;
    events.add(event.apply(reappliedNumber));
    kept.add(new Kept(main, false));
    return reappliedNumber;
  }

  record Kept(MainSnapshot main, boolean scaffolding) {}
}
