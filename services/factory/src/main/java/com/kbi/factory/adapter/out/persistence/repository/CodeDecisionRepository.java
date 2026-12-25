package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.CodeDecisionEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Insert and read only: the service's database role cannot change or delete decisions. */
public interface CodeDecisionRepository extends Repository<CodeDecisionEntity, UUID> {

  /** Inserts a decision. */
  void save(CodeDecisionEntity decision);

  /** The decisions of a kind on a code version of a run, oldest first. */
  @Query(
      """
      select d from CodeDecisionEntity d
      where d.decided.runId = :runId and d.decided.codeVersionNumber = :version
        and d.decided.decision = :decision
      order by d.createdAt
      """)
  List<CodeDecisionEntity> onVersion(
      @Param("runId") UUID runId,
      @Param("version") int codeVersionNumber,
      @Param("decision") String decision,
      Limit limit);
}
