package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunDecisionEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Insert and read only: the service's database role cannot change or delete decisions. */
public interface RunDecisionRepository extends Repository<RunDecisionEntity, UUID> {

  /** Inserts a decision. */
  void save(RunDecisionEntity decision);

  /** The decisions of a kind on a design version of a run, oldest first. */
  @Query(
      """
      select d from RunDecisionEntity d
      where d.content.runId = :runId and d.content.designVersionNumber = :version
          and d.content.decision = :decision
      order by d.createdAt
      """)
  List<RunDecisionEntity> onDesign(
      @Param("runId") UUID runId,
      @Param("version") int designVersionNumber,
      @Param("decision") String decision,
      Limit limit);

  /** The highest design version of the project, other than one, that completed an approval. */
  @Query(
      """
      select max(d.content.designVersionNumber) from RunDecisionEntity d
      where d.content.projectId = :projectId and d.completesApproval = true
          and d.content.designVersionNumber <> :otherThan
      """)
  Optional<Integer> lastApproved(
      @Param("projectId") UUID projectId, @Param("otherThan") int otherThan);

  /** The highest design version of the project, other than one, the person decided on. */
  @Query(
      """
      select max(d.content.designVersionNumber) from RunDecisionEntity d
      where d.content.projectId = :projectId and d.approverSubject = :subject
          and d.content.designVersionNumber <> :otherThan
      """)
  Optional<Integer> lastDecided(
      @Param("projectId") UUID projectId,
      @Param("subject") String subject,
      @Param("otherThan") int otherThan);
}
