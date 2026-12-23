package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.SubmissionRequestEntity;
import com.kbi.factory.adapter.out.persistence.entity.SubmissionRequestKey;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The request records and the version numbers of submissions. */
public interface SubmissionRequestRepository
    extends Repository<SubmissionRequestEntity, SubmissionRequestKey> {

  /** What the request ID stored. */
  Optional<SubmissionRequestEntity> findById(SubmissionRequestKey id);

  /**
   * Inserts the record unless the request ID has one; returns the rows inserted. It waits for an
   * insert of the same ID that has not committed yet.
   */
  @Modifying
  @Query(
      nativeQuery = true,
      value =
          """
          insert into submission_request
            (project_id, request_id, submission_kind, run_id, claim_id, payload_sha256,
             version_number, created_at, updated_at, created_by, updated_by)
          values (:projectId, :requestId, :kind, :runId, :claimId, :digest, :version, :at, :at,
                  :actor, :actor)
          on conflict (project_id, request_id) do nothing
          """)
  int insertIfNew(
      @Param("projectId") UUID projectId,
      @Param("requestId") UUID requestId,
      @Param("kind") String kind,
      @Param("runId") UUID runId,
      @Param("claimId") UUID claimId,
      @Param("digest") String digest,
      @Param("version") int version,
      @Param("at") Instant at,
      @Param("actor") String actor);

  /**
   * Takes the project's next version number of the kind. The row stays locked until the transaction
   * ends, so concurrent submissions get consecutive numbers and a rolled back one leaves no gap.
   */
  @Query(
      nativeQuery = true,
      value =
          """
          insert into submission_sequence
            (project_id, submission_kind, last_number, created_at, updated_at, created_by,
             updated_by)
          values (:projectId, :kind, 1, :at, :at, :actor, :actor)
          on conflict (project_id, submission_kind) do update
            set last_number = submission_sequence.last_number + 1,
                updated_at = excluded.updated_at,
                updated_by = excluded.updated_by
          returning last_number
          """)
  int nextNumber(
      @Param("projectId") UUID projectId,
      @Param("kind") String kind,
      @Param("at") Instant at,
      @Param("actor") String actor);
}
