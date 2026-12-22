package com.kbi.factory.adapter.out.logging;

import com.kbi.factory.application.port.out.AuditJournal;
import com.kbi.factory.domain.model.AuditEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Writes each recorded audit event to the structured service log (PRD-001 audit storage). */
public final class AuditLogJournal implements AuditJournal {

  private static final Logger LOG = LoggerFactory.getLogger(AuditLogJournal.class);

  @Override
  public void published(AuditEvent event) {
    LOG.atInfo()
        .addKeyValue("audit.event_id", event.id())
        .addKeyValue("audit.actor", event.actor())
        .addKeyValue("audit.project_id", event.projectId().value())
        .addKeyValue("audit.action", event.action())
        .addKeyValue("audit.target", event.target())
        .log("audit event");
  }
}
