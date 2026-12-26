package com.kbi.etl.application.service;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.port.in.ReadSchemaUseCase;
import com.kbi.etl.application.port.in.RegisterSchemaUseCase;
import com.kbi.etl.application.port.out.RecordChecks;
import com.kbi.etl.application.port.out.SchemaStore;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.domain.exception.InvalidRequestException;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Role;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceSchema;

/** The schemas of the sources (PRD-017 FR-005). */
public final class SchemaService implements RegisterSchemaUseCase, ReadSchemaUseCase {

  private final SourceStore sources;
  private final SchemaStore schemas;
  private final RecordChecks checks;
  private final AuditTrail audit;

  /** Keeps schemas of registered sources. */
  public SchemaService(
      SourceStore sources, SchemaStore schemas, RecordChecks checks, AuditPorts audit) {
    this.sources = sources;
    this.schemas = schemas;
    this.checks = checks;
    this.audit = new AuditTrail(audit);
  }

  @Override
  public SourceSchema register(Caller caller, SourceName source, String document) {
    caller.require(Role.ADMINISTRATOR);
    if (sources.find(source).isEmpty()) {
      throw new ResourceNotFoundException("Source");
    }
    checks
        .refusal(document)
        .ifPresent(reason -> {
          throw new InvalidRequestException("INVALID_SCHEMA", reason);
        });
    int version = schemas.latest(source).map(SourceSchema::version).orElse(0) + 1;
    SourceSchema schema =
        new SourceSchema(source, version, document, audit.now(), caller.subject());
    AuditEvent event =
        audit.event(
            caller.subject(),
            AuditAction.SCHEMA_REGISTERED,
            "source/" + source.value() + "/schema/" + version,
            schema.changedAt());
    schemas.insert(schema, event);
    audit.published(event);
    return schema;
  }

  @Override
  public SourceSchema readSchema(Caller caller, SourceName source) {
    caller.require(Role.READER);
    return schemas.latest(source).orElseThrow(() -> new ResourceNotFoundException("Schema"));
  }
}
