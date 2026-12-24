package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunScaffoldEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Insert and read only: the service's database role cannot change or delete scaffolds. */
public interface RunScaffoldRepository extends Repository<RunScaffoldEntity, UUID> {

  /** Inserts the scaffold. */
  void save(RunScaffoldEntity scaffold);

  /** The scaffold of the run. */
  Optional<RunScaffoldEntity> findById(UUID runId);

  /** Whether the run has a scaffold. */
  boolean existsById(UUID runId);
}
