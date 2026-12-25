package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The run rows. */
public interface RunRepository extends Repository<RunEntity, UUID> {

  /** Inserts a new run. */
  void save(RunEntity run);

  /** The run with this ID in this project. */
  Optional<RunEntity> findByIdAndProjectId(UUID id, UUID projectId);

  /** The runs of a project below a number, newest first. */
  List<RunEntity> findByProjectIdAndRunNumberLessThanOrderByRunNumberDesc(
      UUID projectId, int beforeNumber, Limit limit);

  /** The lowest-numbered run of the project in the state. */
  Optional<RunEntity> findFirstByProjectIdAndRunStateOrderByRunNumber(
      UUID projectId, String runState);

  /** How many runs of the project are in none of the given states. */
  long countByProjectIdAndRunStateNotIn(UUID projectId, List<String> states);

  /**
   * Runs that have waited for a person since {@code waitingBefore} or earlier and had no reminder
   * in this wait after {@code remindedBefore}, the longest waiting first.
   */
  @Query(
      """
      select r from RunEntity r
      where r.runState in ('WAITING_FOR_APPROVAL', 'PAUSED') and r.updatedAt <= :waitingBefore
        and not exists (select 1 from RunReminderEntity m
                        where m.reminded.runId = r.id and m.reminded.runVersion = r.rowVersion
                          and m.createdAt > :remindedBefore)
      order by r.updatedAt, r.id
      """)
  List<RunEntity> dueForReminder(
      @Param("waitingBefore") Instant waitingBefore,
      @Param("remindedBefore") Instant remindedBefore,
      Limit limit);

  /** Changes the state only if the run still has the expected version; returns the rows changed. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update RunEntity r
      set r.runState = :state, r.rowVersion = r.rowVersion + 1, r.updatedAt = :at,
          r.updatedBy = :actor
      where r.id = :id and r.rowVersion = :expected
      """)
  int updateIfUnchanged(
      @Param("id") UUID id,
      @Param("expected") long expected,
      @Param("state") String state,
      @Param("at") Instant at,
      @Param("actor") String actor);

  /**
   * Locks the run until the transaction ends, without changing it; returns no row when the run no
   * longer has the expected version.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "update RunEntity r set r.rowVersion = r.rowVersion"
          + " where r.id = :id and r.rowVersion = :expected")
  int lockIfUnchanged(@Param("id") UUID id, @Param("expected") long expected);

  /**
   * Takes the project's next run number. The row stays locked until the transaction ends, so
   * concurrent starts count the unfinished runs one after another.
   */
  @Query(
      nativeQuery = true,
      value =
          """
          insert into run_sequence
            (project_id, last_number, created_at, updated_at, created_by, updated_by)
          values (:projectId, 1, :at, :at, :actor, :actor)
          on conflict (project_id) do update
            set last_number = run_sequence.last_number + 1,
                updated_at = excluded.updated_at,
                updated_by = excluded.updated_by
          returning last_number
          """)
  int nextNumber(
      @Param("projectId") UUID projectId, @Param("at") Instant at, @Param("actor") String actor);
}
