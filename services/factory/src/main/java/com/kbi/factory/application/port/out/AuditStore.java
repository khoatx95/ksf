package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.AuditEvent;

/** Stores the audit event of a change that no other store writes. */
public interface AuditStore {

  /** Saves the event. */
  void save(AuditEvent event);
}
