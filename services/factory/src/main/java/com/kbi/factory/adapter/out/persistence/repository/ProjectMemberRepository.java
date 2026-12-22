package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.ProjectMemberEntity;
import com.kbi.factory.adapter.out.persistence.entity.ProjectMemberKey;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.repository.Repository;

/** The member rows of projects. */
public interface ProjectMemberRepository extends Repository<ProjectMemberEntity, ProjectMemberKey> {

  /** Inserts the row. */
  void save(ProjectMemberEntity member);

  /** Deletes the row. */
  void delete(ProjectMemberEntity member);

  /** Whether the subject belongs to the project. */
  boolean existsByIdProjectIdAndIdMemberSubject(UUID projectId, String memberSubject);

  /** The rows of one project, bounded by the limit. */
  List<ProjectMemberEntity> findByIdProjectId(UUID projectId, Limit limit);
}
