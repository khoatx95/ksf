package com.kbi.etl.application.service;

import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.AuditEvent;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** Builds audit events and publishes the stored ones; shared by the services. */
final class AuditTrail {

  private final AuditPorts ports;

  AuditTrail(AuditPorts ports) {
    this.ports = ports;
  }

  /** The time of a change, at the precision the database keeps. */
  Instant now() {
    return ports.clock().instant().truncatedTo(ChronoUnit.MICROS);
  }

  AuditEvent event(String actor, AuditAction action, String target, Instant at) {
    return new AuditEvent(
        UUID.randomUUID(), actor, action, target, at, ports.traces().currentTraceId());
  }

  /** Writes a stored event to the log. */
  void published(AuditEvent event) {
    ports.journal().published(event);
  }

  /** Stores and publishes the event of a change that has no store of its own. */
  void record(String actor, AuditAction action, String target) {
    AuditEvent event = event(actor, action, target, now());
    ports.store().append(event);
    published(event);
  }
}
