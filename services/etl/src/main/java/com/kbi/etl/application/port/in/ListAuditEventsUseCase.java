package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.domain.model.AuditEvent;

/** Reads the audit trail. */
public interface ListAuditEventsUseCase {

  /** The events, newest first; administrators only. */
  Page<AuditEvent> list(Caller caller, PageQuery query);
}
