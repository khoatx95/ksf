package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunCheckFailureEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunCheckFailureKey;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The failures of CI checks. */
public interface RunCheckFailureRepository
    extends Repository<RunCheckFailureEntity, RunCheckFailureKey> {

  /** Inserts the row. */
  void save(RunCheckFailureEntity failure);

  /** The failures of the run's commit. */
  List<RunCheckFailureEntity> findByIdRunIdAndIdCommitSha(
      UUID runId, String commitSha, Limit limit);

  /** Marks that nothing is left to ask for the check on the commit. */
  @Modifying
  @Query(
      """
      update RunCheckFailureEntity f
      set f.rerunAsked = true, f.updatedAt = :now, f.updatedBy = :actor
      where f.id.runId = :runId and f.id.commitSha = :commit and f.id.ciCheckName = :check
      """)
  void rerunAsked(
      @Param("runId") UUID runId,
      @Param("commit") String commit,
      @Param("check") String check,
      @Param("now") Instant now,
      @Param("actor") String actor);
}
