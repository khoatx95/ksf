package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.ClearedAlarmEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.repository.Repository;

/** Insert and read only: the service's database role cannot change or delete cleared alarms. */
public interface ClearedAlarmRepository extends Repository<ClearedAlarmEntity, UUID> {

  /** Inserts a cleared alarm. */
  void save(ClearedAlarmEntity alarm);

  /** The cleared alarms of the run, oldest first. */
  List<ClearedAlarmEntity> findByRunIdOrderByCreatedAtAscAlarmIdAsc(UUID runId, Limit limit);

  /** How many alarms of the run were cleared. */
  int countByRunId(UUID runId);
}
