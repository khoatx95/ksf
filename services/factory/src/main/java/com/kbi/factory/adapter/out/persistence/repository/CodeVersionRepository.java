package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.CodeVersionEntity;
import com.kbi.factory.adapter.out.persistence.entity.VersionKey;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Insert and read only: the service's database role cannot change or delete code versions. */
public interface CodeVersionRepository extends Repository<CodeVersionEntity, VersionKey> {

  /** Inserts the version. */
  void save(CodeVersionEntity version);

  /** The version with this number in the project. */
  Optional<CodeVersionEntity> findById(VersionKey id);

  /** The number of the run's latest version; 0 while it has none. */
  @Query(
      "select coalesce(max(v.id.versionNumber), 0) from CodeVersionEntity v where v.runId = :runId")
  int latestNumber(@Param("runId") UUID runId);
}
