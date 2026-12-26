package com.kbi.etl.adapter.out.logging;

import com.kbi.etl.application.port.out.AuditJournal;
import com.kbi.etl.domain.model.AuditEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Writes each recorded audit event to the structured service log (PRD-015 audit storage). */
public final class AuditLogJournal implements AuditJournal {

  private static final Logger LOG = LoggerFactory.getLogger(AuditLogJournal.class);

  @Override
  public void published(AuditEvent event) {
    LOG.atInfo()
        .addKeyValue("audit.event_id", event.id())
        .addKeyValue("audit.actor", event.actor())
        .addKeyValue("audit.action", event.action())
        .addKeyValue("audit.target", event.target())
        .log("audit event");
  }
}
