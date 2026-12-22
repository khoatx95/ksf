package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.AuditEventEntity;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Insert only: the service's database role cannot change or delete audit events. */
public interface AuditEventRepository extends Repository<AuditEventEntity, UUID> {

  /** Inserts the event. */
  void save(AuditEventEntity event);
}
