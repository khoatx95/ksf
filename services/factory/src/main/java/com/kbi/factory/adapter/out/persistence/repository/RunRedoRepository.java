package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunEntity;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The redone designs of runs; inserted and read only. */
public interface RunRedoRepository extends Repository<RunEntity, UUID> {

  /** Records one more redo, after which the code versions so far no longer count. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      nativeQuery = true,
      value =
          """
          insert into run_redo
            (run_id, redo_number, code_floor, created_at, updated_at, created_by, updated_by)
          select :runId,
                 (select count(*) from run_redo where run_id = :runId) + 1,
                 coalesce((select max(version_number) from code_version where run_id = :runId), 0),
                 :at, :at, :actor, :actor
          """)
  int record(@Param("runId") UUID runId, @Param("at") Instant at, @Param("actor") String actor);

  /** How often the run's design was redone. */
  @Query(nativeQuery = true, value = "select count(*) from run_redo where run_id = :runId")
  int count(@Param("runId") UUID runId);

  /** The latest code version that a redo left behind; 0 while the design was never redone. */
  @Query(
      nativeQuery = true,
      value = "select coalesce(max(code_floor), 0) from run_redo where run_id = :runId")
  int codeFloor(@Param("runId") UUID runId);
}
