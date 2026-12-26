package com.kbi.etl.support;

import com.kbi.etl.application.port.out.AuditStore;
import com.kbi.etl.domain.model.AuditEvent;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** An audit trail that keeps nothing. */
final class NoAudit implements AuditStore {

  @Override
  public void append(AuditEvent event) {
    // Tests of the trail use the database.
  }

  @Override
  public List<AuditEvent> list(int limit, @Nullable String before) {
    return List.of();
  }

  @Override
  public String position(AuditEvent event) {
    throw new UnsupportedOperationException();
  }
}
