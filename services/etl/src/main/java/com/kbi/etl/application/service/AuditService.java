package com.kbi.etl.application.service;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.port.in.ListAuditEventsUseCase;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Role;

/** Reads the audit trail. */
public final class AuditService implements ListAuditEventsUseCase {

  private final AuditPorts ports;

  /** Reads from the store. */
  public AuditService(AuditPorts ports) {
    this.ports = ports;
  }

  @Override
  public Page<AuditEvent> list(Caller caller, PageQuery query) {
    caller.require(Role.ADMINISTRATOR);
    return Page.of(
        ports.store().list(query.limit() + 1, query.after()),
        query.limit(),
        event -> ports.store().position(event));
  }
}
