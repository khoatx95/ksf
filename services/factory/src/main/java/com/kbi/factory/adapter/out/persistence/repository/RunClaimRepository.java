package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunClaimEntity;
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

/** The claim rows. */
public interface RunClaimRepository extends Repository<RunClaimEntity, UUID> {

  /** Inserts a new claim. */
  void save(RunClaimEntity claim);

  /** The claim on the run. */
  Optional<RunClaimEntity> findByRunId(UUID runId);

  /** The claim with this ID in this project. */
  Optional<RunClaimEntity> findByProjectIdAndClaimId(UUID projectId, UUID claimId);

  /** The claims that expired by then, the longest expired first. */
  List<RunClaimEntity> findByExpiresAtLessThanEqualOrderByExpiresAt(Instant now, Limit limit);

  /** Whether the run has a claim at all. */
  boolean existsByRunId(UUID runId);

  /** Ends the claim on the run. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from RunClaimEntity c where c.runId = :runId")
  void deleteClaim(@Param("runId") UUID runId);

  /** Ends the claim only if it has expired by then; returns the rows removed. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from RunClaimEntity c where c.runId = :runId and c.expiresAt <= :now")
  int deleteExpired(@Param("runId") UUID runId, @Param("now") Instant now);

  /**
   * Extends the unexpired claims of this person in the project that belong to the session or have
   * the claim ID.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update RunClaimEntity c
      set c.expiresAt = :until, c.updatedAt = :now, c.updatedBy = :holder
      where c.projectId = :projectId and c.holderSubject = :holder and c.expiresAt > :now
          and (c.holderSession = :session or c.claimId = :claimId)
      """)
  void renew(
      @Param("projectId") UUID projectId,
      @Param("holder") String holder,
      @Param("session") String session,
      @Param("claimId") @Nullable UUID claimId,
      @Param("now") Instant now,
      @Param("until") Instant until);
}
