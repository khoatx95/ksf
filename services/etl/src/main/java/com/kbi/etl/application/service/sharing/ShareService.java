package com.kbi.etl.application.service.sharing;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.DataAccess;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.ShareState;
import com.kbi.etl.application.port.in.ApplySharesUseCase;
import com.kbi.etl.application.port.in.ReadSharesUseCase;
import com.kbi.etl.application.service.AuditTrail;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.SharePorts;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Role;

/** Shows the shares to those who answer for them, and ends them on request. */
public final class ShareService implements ReadSharesUseCase {

  private final SharePorts ports;
  private final AuditTrail audit;
  private final ApplySharesUseCase applier;

  /** Reads the store; a revoked share is applied at once. */
  public ShareService(SharePorts ports, AuditPorts audit, ApplySharesUseCase applier) {
    this.ports = ports;
    this.audit = new AuditTrail(audit);
    this.applier = applier;
  }

  @Override
  public Page<ShareState> list(Caller caller, PageQuery page) {
    caller.require(Role.OPERATOR);
    String after = page.after();
    return Page.of(
        ports.store().list().stream()
            .filter(state -> after == null || state.share().name().compareTo(after) > 0)
            .limit(page.limit() + 1L)
            .toList(),
        page.limit(),
        state -> state.share().name());
  }

  @Override
  public Page<DataAccess> accesses(Caller caller, String name, PageQuery page) {
    caller.require(Role.OPERATOR);
    return Page.of(
        ports.accesses().list(find(name).share(), page.limit() + 1, page.after()),
        page.limit(),
        ports.accesses()::position);
  }

  @Override
  public ShareState revoke(Caller caller, String name) {
    caller.require(Role.ADMINISTRATOR);
    find(name);
    AuditEvent event =
        audit.event(caller.subject(), AuditAction.SHARE_REVOKED, "share/" + name, audit.now());
    if (ports.store().revoke(name, event)) {
      audit.published(event);
    }
    applier.apply();
    return find(name);
  }

  private ShareState find(String name) {
    return ports.store().list().stream()
        .filter(state -> state.share().name().equals(name))
        .findFirst()
        .orElseThrow(() -> new ResourceNotFoundException("Share"));
  }
}
