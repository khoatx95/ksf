package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.InputVersionEntity;
import com.kbi.factory.adapter.out.persistence.entity.InputVersionKey;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Insert and read only: the service's database role cannot change or delete input versions. */
public interface InputVersionRepository extends Repository<InputVersionEntity, InputVersionKey> {

  /** Inserts the version. */
  void save(InputVersionEntity version);

  /** The version with this key. */
  Optional<InputVersionEntity> findById(InputVersionKey id);

  /** The versions of a project after a number, in number order, without their content. */
  List<InputVersionSummary> findByIdProjectIdAndIdVersionNumberGreaterThanOrderByIdVersionNumber(
      UUID projectId, int afterNumber, Limit limit);

  /**
   * Takes the project's next version number. The row stays locked until the transaction ends, so
   * concurrent submissions get consecutive numbers and a rolled back one leaves no gap.
   */
  @Query(
      nativeQuery = true,
      value =
          """
          insert into input_sequence
            (project_id, last_number, created_at, updated_at, created_by, updated_by)
          values (:projectId, 1, :at, :at, :actor, :actor)
          on conflict (project_id) do update
            set last_number = input_sequence.last_number + 1,
                updated_at = excluded.updated_at,
                updated_by = excluded.updated_by
          returning last_number
          """)
  int nextNumber(
      @Param("projectId") UUID projectId, @Param("at") Instant at, @Param("actor") String actor);
}
