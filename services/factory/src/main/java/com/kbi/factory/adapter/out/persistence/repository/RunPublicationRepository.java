package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunPublicationEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The publications of runs. */
public interface RunPublicationRepository extends Repository<RunPublicationEntity, UUID> {

  /** Inserts the row, or writes what changed of it. */
  void save(RunPublicationEntity publication);

  /** The publication of the run of this project. */
  Optional<RunPublicationEntity> findByRunIdAndProjectId(UUID runId, UUID projectId);

  /** Those to look at: of unfinished runs, marked since the last look or not looked at lately. */
  @Query(
      value =
          """
          select p.*
          from run_publication p
          join pipeline_run r on r.id = p.run_id
          where p.pull_number is not null
            and r.run_state not in ('COMPLETED', 'STOPPED')
            and (p.checked_at is null or p.checked_at < :staleBefore
              or p.check_due_at > p.checked_at)
          order by p.checked_at nulls first, p.run_id
          """,
      nativeQuery = true)
  List<RunPublicationEntity> due(@Param("staleBefore") Instant staleBefore, Limit batch);

  /** Marks the publications of the repository to be looked at. */
  @Modifying
  @Query(
      value =
          """
          update run_publication set check_due_at = :now
          where repository = :repository and pull_number is not null
          """,
      nativeQuery = true)
  void markDue(@Param("repository") String repository, @Param("now") Instant now);

  /** Notes a look. */
  @Modifying
  @Query(
      value = "update run_publication set checked_at = :now where run_id = :runId",
      nativeQuery = true)
  void looked(@Param("runId") UUID runId, @Param("now") Instant now);

  /** Notes the commit that the team has to review, or none. */
  @Modifying
  @Query(
      value = "update run_publication set unreviewed_commit = :commit where run_id = :runId",
      nativeQuery = true)
  void unreviewed(@Param("runId") UUID runId, @Param("commit") @Nullable String commit);
}
