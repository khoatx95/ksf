package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.DesignVersionEntity;
import com.kbi.factory.adapter.out.persistence.entity.VersionKey;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Insert and read only: the service's database role cannot change or delete design versions. */
public interface DesignVersionRepository extends Repository<DesignVersionEntity, VersionKey> {

  /** Inserts the version. */
  void save(DesignVersionEntity version);

  /** The version with this number. */
  Optional<DesignVersionEntity> findById(VersionKey id);

  /** The latest version written for a run. */
  Optional<DesignVersionEntity> findFirstByRunIdOrderByIdVersionNumberDesc(UUID runId);
}
