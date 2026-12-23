package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.SpecVersionEntity;
import com.kbi.factory.adapter.out.persistence.entity.VersionKey;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Insert and read only: the service's database role cannot change or delete spec versions. */
public interface SpecVersionRepository extends Repository<SpecVersionEntity, VersionKey> {

  /** Inserts the version. */
  void save(SpecVersionEntity version);

  /** The version with this key. */
  Optional<SpecVersionEntity> findById(VersionKey id);

  /** The latest version written for a run. */
  Optional<SpecVersionEntity> findFirstByRunIdOrderByIdVersionNumberDesc(UUID runId);
}
