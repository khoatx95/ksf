package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.CodeReviewEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Insert and read only: the service's database role cannot change or delete reviews. */
public interface CodeReviewRepository extends Repository<CodeReviewEntity, UUID> {

  /** Inserts a review. */
  void save(CodeReviewEntity review);

  /** The review of this build. */
  Optional<CodeReviewEntity> findById(UUID buildId);

  /** The review of the run's latest reviewed code version. */
  Optional<CodeReviewEntity> findFirstByRunIdOrderByVersionNumberDescCreatedAtDesc(UUID runId);
}
