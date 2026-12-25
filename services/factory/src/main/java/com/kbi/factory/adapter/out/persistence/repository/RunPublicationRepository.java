package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunPublicationEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** The publications of runs. */
public interface RunPublicationRepository extends Repository<RunPublicationEntity, UUID> {

  /** Inserts the row, or writes what changed of it. */
  void save(RunPublicationEntity publication);

  /** The publication of the run of this project. */
  Optional<RunPublicationEntity> findByRunIdAndProjectId(UUID runId, UUID projectId);
}
