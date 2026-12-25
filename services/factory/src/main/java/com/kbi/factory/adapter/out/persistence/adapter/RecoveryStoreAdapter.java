package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.repository.RunJobRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRedoRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunScaffoldRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunStepRepository;
import com.kbi.factory.adapter.out.persistence.repository.ScaffoldFileRepository;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.port.out.RecoveryStore;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.RunId;
import java.util.Optional;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

/** Brings paused runs back in PostgreSQL, each change as one transaction. */
public final class RecoveryStoreAdapter implements RecoveryStore {

  private final RunStore runStore;
  private final RunJobRepository jobs;
  private final RunStepRepository steps;
  private final RunScaffoldRepository scaffolds;
  private final ScaffoldFileRepository files;
  private final RunRedoRepository redos;
  private final TransactionOperations transactions;

  /** Changes runs through {@code runStore}. */
  public RecoveryStoreAdapter(
      RunStore runStore,
      RunJobRepository jobs,
      RunStepRepository steps,
      RunScaffoldRepository scaffolds,
      ScaffoldFileRepository files,
      RunRedoRepository redos,
      TransactionOperations transactions) {
    this.runStore = runStore;
    this.jobs = jobs;
    this.steps = steps;
    this.scaffolds = scaffolds;
    this.files = files;
    this.redos = redos;
    this.transactions = transactions;
  }

  @Override
  public Optional<FactoryStep> lastStep(RunId runId) {
    return jobs.findFirstByRunIdOrderByCreatedAtDesc(runId.value())
        .map(job -> FactoryStep.valueOf(job.getStepName()));
  }

  @Override
  public void resume(RunChangeCommand change) {
    transactions.executeWithoutResult(status -> {
      // Changes the run first: it fails when the run changed.
      runStore.apply(change);
      steps.reset(change.after().id().value());
    });
  }

  @Override
  public void redoDesign(RunChangeCommand change) {
    transactions.executeWithoutResult(status -> {
      runStore.apply(change);
      UUID runId = change.after().id().value();
      steps.reset(runId);
      files.remove(runId);
      scaffolds.remove(runId);
      redos.record(runId, change.transition().occurredAt(), change.transition().actor());
    });
  }
}
