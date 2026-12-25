package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunMainFileEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunMainFileKey;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.repository.Repository;

/** The files of the times runs took {@code main}; inserted and read only. */
public interface RunMainFileRepository extends Repository<RunMainFileEntity, RunMainFileKey> {

  /** Inserts the files of one time. */
  void saveAll(Iterable<RunMainFileEntity> files);

  /** The files of one time, by path. */
  List<RunMainFileEntity> findByIdRunIdAndIdMainNumberOrderByIdFilePath(
      UUID runId, int mainNumber, Limit limit);
}
