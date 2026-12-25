package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.CodeFileEntity;
import com.kbi.factory.adapter.out.persistence.entity.CodeFileKey;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Insert and read only: the service's database role cannot change or delete code files. */
public interface CodeFileRepository extends Repository<CodeFileEntity, CodeFileKey> {

  /** Inserts the files. */
  void saveAll(Iterable<CodeFileEntity> files);

  /** What the run's versions did last to each file they touched, in path order. */
  @Query(
      "select f from CodeFileEntity f where f.runId = :runId and f.id.versionNumber ="
          + " (select max(g.id.versionNumber) from CodeFileEntity g"
          + " where g.runId = :runId and g.id.filePath = f.id.filePath)"
          + " order by f.id.filePath")
  List<CodeFileEntity> of(@Param("runId") UUID runId, Limit limit);

  /** The changes of the run's versions up to this one to files under src/test/, oldest first. */
  @Query(
      "select f from CodeFileEntity f where f.runId = :runId and f.id.versionNumber <= :upTo"
          + " and f.id.filePath like 'src/test/%' order by f.id.versionNumber, f.id.filePath")
  List<CodeFileEntity> tests(@Param("runId") UUID runId, @Param("upTo") int upTo, Limit limit);

  /** What the run's versions up to this one did last to the file. */
  Optional<CodeFileEntity>
      findFirstByRunIdAndIdFilePathAndIdVersionNumberLessThanEqualOrderByIdVersionNumberDesc(
          UUID runId, String filePath, int versionNumber);
}
