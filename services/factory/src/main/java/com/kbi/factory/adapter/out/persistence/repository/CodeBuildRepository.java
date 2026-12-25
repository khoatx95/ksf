package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.CodeBuildEntity;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The builds; a build is taken and ended with a conditional update, so it happens once. */
public interface CodeBuildRepository extends Repository<CodeBuildEntity, UUID> {

  /** Inserts a queued build. */
  void save(CodeBuildEntity build);

  /** The build with this identifier. */
  Optional<CodeBuildEntity> findById(UUID id);

  /** The latest attempt at the latest code version of the run. */
  Optional<CodeBuildEntity> findFirstByRunIdOrderByVersionNumberDescCreatedAtDesc(UUID runId);

  /** How many attempts at this code version ended in an outage since the run was last resumed. */
  @Query(
      """
      select count(b) from CodeBuildEntity b
      where b.runId = :runId and b.versionNumber = :version and b.buildStatus = 'OUTAGE'
        and not exists (select 1 from RunTransitionEntity t
                        where t.id.runId = b.runId and t.eventName in ('RETRY', 'RESUME')
                          and t.createdAt >= b.createdAt)
      """)
  int outagesSinceResume(@Param("runId") UUID runId, @Param("version") int versionNumber);

  /** Due builds of runs that still wait for them, the longest waiting first. */
  @Query(
      """
      select b from CodeBuildEntity b, RunEntity r
      where r.id = b.runId and r.runState = 'FACTORY_RUNNING'
        and b.buildStatus = 'QUEUED' and b.availableAt <= :now
      order by b.availableAt, b.id
      """)
  List<CodeBuildEntity> findDue(@Param("now") Instant now, Limit limit);

  /** Gives the build to the runner if it still waits; returns the rows changed. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update CodeBuildEntity b
      set b.buildStatus = 'CLAIMED', b.claimedAt = :now, b.heartbeatAt = :now,
          b.updatedAt = :now, b.updatedBy = :actor
      where b.id = :id and b.buildStatus = 'QUEUED'
      """)
  int claim(@Param("id") UUID id, @Param("now") Instant now, @Param("actor") String actor);

  /** Records that the runner still holds these builds. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update CodeBuildEntity b
      set b.heartbeatAt = :now, b.updatedAt = :now, b.updatedBy = :actor
      where b.id in :ids and b.buildStatus = 'CLAIMED'
      """)
  int heartbeat(
      @Param("ids") Collection<UUID> ids, @Param("now") Instant now, @Param("actor") String actor);

  /** Ends a build that is still open; returns the rows changed. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update CodeBuildEntity b
      set b.buildStatus = :status, b.findings.errors = :errors,
          b.findings.missingLibraries = :missing, b.findings.buildLog = :log,
          b.finishedAt = :now, b.updatedAt = :now, b.updatedBy = :actor
      where b.id = :id and b.buildStatus in ('QUEUED', 'CLAIMED')
      """)
  int finish(
      @Param("id") UUID id,
      @Param("status") String status,
      @Param("errors") String errors,
      @Param("missing") String missingLibraries,
      @Param("log") String log,
      @Param("now") Instant now,
      @Param("actor") String actor);
}
