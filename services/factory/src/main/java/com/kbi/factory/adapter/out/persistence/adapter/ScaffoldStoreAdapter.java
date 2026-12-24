package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.RunScaffoldEntity;
import com.kbi.factory.adapter.out.persistence.entity.ScaffoldFileEntity;
import com.kbi.factory.adapter.out.persistence.entity.ScaffoldFileKey;
import com.kbi.factory.adapter.out.persistence.repository.RunScaffoldRepository;
import com.kbi.factory.adapter.out.persistence.repository.ScaffoldFileRepository;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.Scaffold;
import com.kbi.factory.domain.model.ScaffoldFile;
import com.kbi.factory.domain.model.StarterRef;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** Stores scaffolds in PostgreSQL, each with all its files in one transaction. */
public final class ScaffoldStoreAdapter implements ScaffoldStore {

  /** More than a starter and a design have: the query stays bounded. */
  private static final Limit MOST = Limit.of(10_000);

  private final RunScaffoldRepository scaffolds;
  private final ScaffoldFileRepository files;
  private final TransactionOperations transactions;

  /** Stores through the repositories. */
  public ScaffoldStoreAdapter(
      RunScaffoldRepository scaffolds,
      ScaffoldFileRepository files,
      TransactionOperations transactions) {
    this.scaffolds = scaffolds;
    this.files = files;
    this.transactions = transactions;
  }

  @Override
  public boolean save(ProjectId projectId, RunId runId, Scaffold scaffold, Instant at) {
    return Objects.requireNonNull(
        transactions.execute(status -> {
          if (scaffolds.existsById(runId.value())) {
            return false;
          }
          scaffolds.save(
              new RunScaffoldEntity(
                  runId.value(),
                  projectId.value(),
                  scaffold.starter().id(),
                  scaffold.starter().version(),
                  String.join("\n", scaffold.locked()),
                  at));
          files.saveAll(
              scaffold.files().stream()
                  .map(file ->
                      new ScaffoldFileEntity(
                          new ScaffoldFileKey(runId.value(), file.path()), file.text(), at))
                  .toList());
          return true;
        }));
  }

  @Override
  public Optional<Scaffold> find(ProjectId projectId, RunId runId) {
    return scaffolds
        .findById(runId.value())
        .filter(found -> found.getProjectId().equals(projectId.value()))
        .map(found ->
            new Scaffold(
                new StarterRef(found.getStarterId(), found.getStarterVersion()),
                files.of(runId.value(), MOST).stream()
                    .map(file -> new ScaffoldFile(file.getId().filePath(), file.getFileText()))
                    .toList(),
                found.getLockedPaths().lines().toList()));
  }

  @Override
  public boolean exists(RunId runId) {
    return scaffolds.existsById(runId.value());
  }
}
