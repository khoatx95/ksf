package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.AuditEvent;

/** Publishes recorded audit events to the service log. */
public interface AuditJournal {

  /** Writes the event to the log after it was stored. */
  void published(AuditEvent event);
}
