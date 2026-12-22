package com.kbi.factory.application.service;

import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.ProjectId;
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

  AuditEvent event(
      String actor, ProjectId projectId, AuditAction action, String target, Instant at) {
    return new AuditEvent(
        UUID.randomUUID(), actor, projectId, action, target, at, ports.traces().currentTraceId());
  }

  /** Writes a stored event to the log. */
  void published(AuditEvent event) {
    ports.journal().published(event);
  }
}
