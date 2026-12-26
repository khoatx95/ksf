package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.AuditEvent;

/** Publishes stored audit events to the service log. */
public interface AuditJournal {

  /** Writes a stored event to the log. */
  void published(AuditEvent event);
}
