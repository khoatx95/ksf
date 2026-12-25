package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunStepEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunStepKey;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The failed attempts of each step of a run. */
public interface RunStepRepository extends Repository<RunStepEntity, RunStepKey> {

  /** The counter of this step, if it ever failed. */
  Optional<RunStepEntity> findById(RunStepKey id);

  /** Forgets the failed attempts of every step of the run. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from RunStepEntity s where s.id.runId = :runId")
  int reset(@Param("runId") UUID runId);

  /** Counts one more failed attempt. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      nativeQuery = true,
      value =
          """
          insert into run_step
            (run_id, step_name, failed_attempts, created_at, updated_at, created_by, updated_by)
          values (:runId, :step, 1, :at, :at, :actor, :actor)
          on conflict (run_id, step_name) do update
            set failed_attempts = run_step.failed_attempts + 1,
                updated_at = excluded.updated_at,
                updated_by = excluded.updated_by
          """)
  int recordFailure(
      @Param("runId") UUID runId,
      @Param("step") String stepName,
      @Param("at") Instant at,
      @Param("actor") String actor);
}
