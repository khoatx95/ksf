package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunMainEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunMainKey;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The times runs took {@code main}; inserted and read only. */
public interface RunMainRepository extends Repository<RunMainEntity, RunMainKey> {

  /** Inserts one time. */
  void save(RunMainEntity main);

  /** The latest time of the run since its design was redone the given number of times. */
  Optional<RunMainEntity> findFirstByIdRunIdAndProjectIdAndRedoNumberOrderByIdMainNumberDesc(
      UUID runId, UUID projectId, int redoNumber);

  /** The latest of those times at which the run was scaffolded. */
  Optional<RunMainEntity>
      findFirstByIdRunIdAndProjectIdAndRedoNumberAndAtScaffoldTrueOrderByIdMainNumberDesc(
          UUID runId, UUID projectId, int redoNumber);

  /** How often the run took {@code main}. */
  int countByIdRunId(UUID runId);

  /** The latest code version that was written to reapply the run; 0 when none was. */
  @Query(
      "select coalesce(max(m.reappliedVersion), 0) from RunMainEntity m where m.id.runId = :runId")
  int reappliedVersion(@Param("runId") UUID runId);
}
