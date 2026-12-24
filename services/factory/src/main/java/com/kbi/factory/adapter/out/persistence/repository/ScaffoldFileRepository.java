package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.ScaffoldFileEntity;
import com.kbi.factory.adapter.out.persistence.entity.ScaffoldFileKey;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Insert and read only: the service's database role cannot change or delete scaffold files. */
public interface ScaffoldFileRepository extends Repository<ScaffoldFileEntity, ScaffoldFileKey> {

  /** Inserts the files. */
  void saveAll(Iterable<ScaffoldFileEntity> files);

  /** The files of a run, in path order. */
  @Query("select f from ScaffoldFileEntity f where f.id.runId = :runId order by f.id.filePath")
  List<ScaffoldFileEntity> of(@Param("runId") UUID runId, Limit limit);
}
