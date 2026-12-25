package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunJobEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The job queue. A job is taken with one conditional update, which PostgreSQL applies to the latest
 * row, so no two workers hold it and none waits for a lock.
 */
public interface RunJobRepository extends Repository<RunJobEntity, UUID> {

  /** The run's latest job. */
  Optional<RunJobEntity> findFirstByRunIdOrderByCreatedAtDesc(UUID runId);

  /** Inserts a queued job. */
  void save(RunJobEntity job);

  /** Due jobs and jobs whose holder stopped responding, the longest waiting first. */
  @Query(
      """
      select j from RunJobEntity j
      where (j.jobStatus = 'QUEUED' and j.availableAt <= :now)
         or (j.jobStatus = 'RUNNING' and j.leasedUntil < :now)
      order by j.availableAt, j.id
      """)
  List<RunJobEntity> findClaimable(@Param("now") Instant now, Limit limit);

  /** Takes the job if it is still as it was read; returns the rows changed. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update RunJobEntity j
      set j.jobStatus = 'RUNNING', j.leaseToken = :token, j.workerId = :worker,
          j.claimedAt = :now, j.leasedUntil = :until, j.updatedAt = :now, j.updatedBy = :actor
      where j.id = :id and j.jobStatus = :status
        and ((j.jobStatus = 'QUEUED' and j.availableAt <= :now)
          or (j.jobStatus = 'RUNNING' and j.leasedUntil < :now))
      """)
  int claim(
      @Param("id") UUID id,
      @Param("status") String status,
      @Param("token") UUID token,
      @Param("worker") UUID worker,
      @Param("now") Instant now,
      @Param("until") Instant leasedUntil,
      @Param("actor") String actor);

  /** Ends or requeues a job its holder still has; returns the rows changed. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update RunJobEntity j
      set j.jobStatus = :status, j.availableAt = :available, j.leasedUntil = null,
          j.updatedAt = :now, j.updatedBy = :actor
      where j.id = :id and j.leaseToken = :token and j.jobStatus = 'RUNNING'
      """)
  int release(
      @Param("id") UUID id,
      @Param("token") UUID token,
      @Param("status") String status,
      @Param("available") Instant availableAt,
      @Param("now") Instant now,
      @Param("actor") String actor);

  /** Cancels the unfinished jobs of a run. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update RunJobEntity j
      set j.jobStatus = 'CANCELLED', j.leasedUntil = null, j.updatedAt = :now, j.updatedBy = :actor
      where j.runId = :runId and j.jobStatus in ('QUEUED', 'RUNNING')
      """)
  int cancel(@Param("runId") UUID runId, @Param("now") Instant now, @Param("actor") String actor);

  /** Extends the leases of one worker's recent jobs. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update RunJobEntity j
      set j.leasedUntil = :until
      where j.workerId = :worker and j.jobStatus = 'RUNNING' and j.claimedAt > :after
      """)
  int renew(
      @Param("worker") UUID worker,
      @Param("after") Instant claimedAfter,
      @Param("until") Instant leasedUntil);
}
