package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.DesignFileEntity;
import com.kbi.factory.adapter.out.persistence.entity.DesignFileKey;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Insert and read only: the service's database role cannot change or delete design files. */
public interface DesignFileRepository extends Repository<DesignFileEntity, DesignFileKey> {

  /** Inserts the file. */
  void save(DesignFileEntity file);

  /** The file with this key. */
  Optional<DesignFileEntity> findById(DesignFileKey id);

  /** The paths of the files of a version, without their content. */
  @Query(
      """
      select f.id.filePath from DesignFileEntity f
      where f.id.projectId = :projectId and f.id.versionNumber = :version
      order by f.id.filePath
      """)
  List<String> paths(
      @Param("projectId") UUID projectId, @Param("version") int version, Limit limit);
}
