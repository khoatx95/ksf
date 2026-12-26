package com.kbi.etl.support;

import com.kbi.etl.application.model.command.NewRunCommand;
import com.kbi.etl.application.model.command.RunChangeCommand;
import com.kbi.etl.application.port.out.JobStore;
import com.kbi.etl.application.port.out.RunStore;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunProgress;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.RunTransition;
import com.kbi.etl.domain.model.RunTrigger;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The jobs and their last runs, as far as somebody only looks at them. */
public final class MemoryRuns implements JobStore, RunStore {

  private final Map<JobName, JobDefinition> jobs = new LinkedHashMap<>();
  private final Map<JobName, Run> runs = new LinkedHashMap<>();

  /** The job ended a run with the state. */
  public Run ended(JobDefinition job, RunState state, Instant at) {
    Run run =
        new Run(
            UUID.randomUUID(),
            job.name(),
            1,
            RunTrigger.SCHEDULE,
            null,
            state,
            new RunProgress(0, null, 0, null),
            null,
            at,
            at,
            at);
    jobs.put(job.name(), job);
    runs.put(job.name(), run);
    return run;
  }

  @Override
  public List<JobDefinition> list(int limit, @Nullable String after) {
    return List.copyOf(jobs.values());
  }

  @Override
  public List<Run> list(JobName job, int limit, @Nullable String before) {
    throw new UnsupportedOperationException();
  }

  @Override
  public List<Run> latestFinished() {
    return List.copyOf(runs.values());
  }

  @Override
  public Optional<JobDefinition> find(JobName name) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Optional<Run> find(UUID id) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Optional<JobDefinition> findVersion(JobName name, int version) {
    throw new UnsupportedOperationException();
  }

  @Override
  public void save(JobDefinition definition, AuditEvent event) {
    throw new UnsupportedOperationException();
  }

  @Override
  public boolean create(NewRunCommand command) {
    throw new UnsupportedOperationException();
  }

  @Override
  public String position(Run run) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Optional<Run> latest(JobName job) {
    throw new UnsupportedOperationException();
  }

  @Override
  public boolean isRead(JobName reader, UUID input) {
    throw new UnsupportedOperationException();
  }

  @Override
  public List<RunTransition> history(UUID id) {
    throw new UnsupportedOperationException();
  }

  @Override
  public void apply(RunChangeCommand command) {
    throw new UnsupportedOperationException();
  }
}
