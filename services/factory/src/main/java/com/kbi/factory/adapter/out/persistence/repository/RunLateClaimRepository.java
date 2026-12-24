package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunClaimEntity;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The claim of each run that may still deliver after it expired (PRD-008 FR-005): the table {@code
 * run_late_claim}, apart from the claims in force.
 */
public interface RunLateClaimRepository extends Repository<RunClaimEntity, UUID> {

  /** Records the claim as the one that may still deliver for its run. */
  @Modifying
  @Query(
      nativeQuery = true,
      value =
          """
          insert into run_late_claim
            (run_id, claim_id, holder_subject, created_at, updated_at, created_by, updated_by)
          values (:runId, :claimId, :holder, :at, :at, :holder, :holder)
          on conflict (run_id) do update
            set claim_id = excluded.claim_id,
                holder_subject = excluded.holder_subject,
                updated_at = excluded.updated_at,
                updated_by = excluded.updated_by
          """)
  void rememberLatest(
      @Param("runId") UUID runId,
      @Param("claimId") UUID claimId,
      @Param("holder") String holder,
      @Param("at") Instant at);

  /** No claim of the run delivers late any more. */
  @Modifying
  @Query(nativeQuery = true, value = "delete from run_late_claim where run_id = :runId")
  void forgetLatest(@Param("runId") UUID runId);

  /** How many records say that this claim of this holder may still deliver: 0 or 1. */
  @Query(
      nativeQuery = true,
      value =
          """
          select count(*) from run_late_claim
          where run_id = :runId and claim_id = :claimId and holder_subject = :holder
          """)
  long countLatest(
      @Param("runId") UUID runId, @Param("claimId") UUID claimId, @Param("holder") String holder);
}
