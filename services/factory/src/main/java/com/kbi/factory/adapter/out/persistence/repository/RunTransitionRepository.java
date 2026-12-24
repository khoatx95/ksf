package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunTransitionEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunTransitionKey;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.repository.Repository;

/** Insert and read only: the history of a run is never changed. */
public interface RunTransitionRepository extends Repository<RunTransitionEntity, RunTransitionKey> {

  /** Inserts a history entry. */
  void save(RunTransitionEntity transition);

  /** The latest entry of a run with this event. */
  Optional<RunTransitionEntity> findFirstByIdRunIdAndEventNameOrderByIdTransitionNumberDesc(
      UUID runId, String eventName);

  /** The entries of a run after a number, oldest first. */
  List<RunTransitionEntity> findByIdRunIdAndIdTransitionNumberGreaterThanOrderByIdTransitionNumber(
      UUID runId, long afterNumber, Limit limit);
}
