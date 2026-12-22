package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.ProjectEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The project rows. */
public interface ProjectRepository extends Repository<ProjectEntity, UUID> {

  /** Inserts a new project. */
  void save(ProjectEntity project);

  /** The project with this ID. */
  Optional<ProjectEntity> findById(UUID id);

  /** Changes the project only if it still has the expected version; returns the rows changed. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update ProjectEntity p
      set p.requiresSecondApprover = :required, p.rowVersion = p.rowVersion + 1,
          p.updatedAt = :at, p.updatedBy = :actor
      where p.id = :id and p.rowVersion = :expected
      """)
  int updateIfUnchanged(
      @Param("id") UUID id,
      @Param("expected") long expected,
      @Param("required") boolean requiresSecondApprover,
      @Param("at") Instant at,
      @Param("actor") String actor);

  /** The member's projects after a name, in name order. */
  @Query(
      """
      select p from ProjectEntity p
      where p.projectName > :after and exists (
        select 1 from ProjectMemberEntity m
        where m.id.projectId = p.id and m.id.memberSubject = :subject)
      order by p.projectName
      """)
  List<ProjectEntity> findPageForMember(
      @Param("subject") String subject, @Param("after") String after, Limit limit);
}
