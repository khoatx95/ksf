package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.CodeUploadEntity;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The uploads that are not complete yet. Removing one removes its parts. */
public interface CodeUploadRepository extends Repository<CodeUploadEntity, UUID> {

  /** Inserts the upload unless the run has one; it waits for an uncommitted insert of another. */
  @Modifying
  @Query(
      nativeQuery = true,
      value =
          """
          insert into code_upload
            (run_id, project_id, request_id, claim_id, holder_subject, payload_sha256, part_count,
             created_at, updated_at, created_by, updated_by)
          values (:runId, :projectId, :requestId, :claimId, :holder, :digest, :parts, :at, :at,
                  :holder, :holder)
          on conflict (run_id) do nothing
          """)
  void insertIfNew(
      @Param("runId") UUID runId,
      @Param("projectId") UUID projectId,
      @Param("requestId") UUID requestId,
      @Param("claimId") UUID claimId,
      @Param("holder") String holder,
      @Param("digest") String digest,
      @Param("parts") int parts,
      @Param("at") Instant at);

  /** Locks the run's upload until the transaction ends. */
  @Modifying(clearAutomatically = true)
  @Query("update CodeUploadEntity u set u.updatedAt = :at where u.runId = :runId")
  void lock(@Param("runId") UUID runId, @Param("at") Instant at);

  /** The run's upload. */
  Optional<CodeUploadEntity> findByRunId(UUID runId);

  /** Removes the run's upload of another request. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from CodeUploadEntity u where u.runId = :runId and u.requestId <> :requestId")
  void deleteOthers(@Param("runId") UUID runId, @Param("requestId") UUID requestId);

  /** Removes the run's upload. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from CodeUploadEntity u where u.runId = :runId")
  void deleteUpload(@Param("runId") UUID runId);

  /** Removes the uploads started before then; returns how many. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from CodeUploadEntity u where u.createdAt < :cutoff")
  int deleteStartedBefore(@Param("cutoff") Instant cutoff);
}
