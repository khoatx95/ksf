package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunScaffoldEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The service's database role cannot change a scaffold; it removes one only when its design is
 * redone (PRD-011).
 */
public interface RunScaffoldRepository extends Repository<RunScaffoldEntity, UUID> {

  /** Inserts the scaffold. */
  void save(RunScaffoldEntity scaffold);

  /** The scaffold of the run. */
  Optional<RunScaffoldEntity> findById(UUID runId);

  /** Removes the run's scaffold, after its files. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from RunScaffoldEntity s where s.runId = :runId")
  int remove(@Param("runId") UUID runId);

  /** Whether the run has a scaffold. */
  boolean existsById(UUID runId);
}
