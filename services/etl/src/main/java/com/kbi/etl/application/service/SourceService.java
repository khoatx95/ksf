package com.kbi.etl.application.service;

import com.kbi.etl.application.model.command.ChangeSourceCommand;
import com.kbi.etl.application.model.command.RegisterSourceCommand;
import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.CredentialStatus;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.Secret;
import com.kbi.etl.application.port.in.ChangeSourceUseCase;
import com.kbi.etl.application.port.in.CheckCredentialUseCase;
import com.kbi.etl.application.port.in.ListSourcesUseCase;
import com.kbi.etl.application.port.in.ReadSourceUseCase;
import com.kbi.etl.application.port.in.RegisterSourceUseCase;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.SourcePorts;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.exception.InvalidSourceException;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import com.kbi.etl.domain.model.AllowedHosts;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.EventSettings;
import com.kbi.etl.domain.model.ExtractionSettings;
import com.kbi.etl.domain.model.Role;
import com.kbi.etl.domain.model.SecretReference;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceDefinition;
import com.kbi.etl.domain.model.SourceName;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** The registry of sources (PRD-015). */
public final class SourceService
    implements RegisterSourceUseCase,
        ChangeSourceUseCase,
        ReadSourceUseCase,
        ListSourcesUseCase,
        CheckCredentialUseCase {

  private final SourcePorts ports;
  private final SourceEndpoints endpoints;
  private final TopicContract topics;
  private final AuditTrail audit;

  /** Keeps sources whose hosts are allowed. */
  public SourceService(
      SourcePorts ports, AllowedHosts allowed, TopicContract topics, AuditPorts audit) {
    this.ports = ports;
    this.endpoints = new SourceEndpoints(allowed, ports.hosts());
    this.topics = topics;
    this.audit = new AuditTrail(audit);
  }

  @Override
  public Source register(Caller caller, RegisterSourceCommand command) {
    caller.require(Role.ADMINISTRATOR);
    verify(command.definition());
    Instant now = audit.now();
    Source source = new Source(command.name(), 1, command.definition(), now, caller.subject());
    AuditEvent event =
        audit.event(caller.subject(), AuditAction.SOURCE_REGISTERED, target(source), now);
    ports.sources().insert(source, event);
    audit.published(event);
    ports.metrics().registered();
    return source;
  }

  @Override
  public Source change(Caller caller, ChangeSourceCommand command) {
    caller.require(Role.ADMINISTRATOR);
    Source current = find(command.name());
    if (current.version() != command.version()) {
      throw new ConflictException("CONCURRENT_CHANGE", "The source changed; read it and try again");
    }
    verify(command.definition());
    Instant now = audit.now();
    Source next = current.changedTo(command.definition(), now, caller.subject());
    AuditAction action = action(current.definition(), next.definition());
    AuditEvent event = audit.event(caller.subject(), action, target(next), now);
    ports.sources().update(next, event);
    audit.published(event);
    if (action == AuditAction.SOURCE_DISABLED) {
      ports.metrics().disabled();
    }
    return next;
  }

  @Override
  public Source read(Caller caller, SourceName name, @Nullable Integer version) {
    caller.require(Role.READER);
    if (version == null) {
      return find(name);
    }
    return ports
        .sources()
        .findVersion(name, version)
        .orElseThrow(() -> new ResourceNotFoundException("Source version"));
  }

  @Override
  public Page<Source> list(Caller caller, PageQuery query) {
    caller.require(Role.READER);
    return Page.of(
        ports.sources().list(query.limit() + 1, query.after()),
        query.limit(),
        source -> source.name().value());
  }

  @Override
  public CredentialStatus check(Caller caller, SourceName name) {
    caller.require(Role.OPERATOR);
    SecretReference reference = find(name).definition().credential();
    if (reference == null) {
      throw new ResourceNotFoundException("Credential");
    }
    Secret secret = ports.secrets().read(reference);
    return new CredentialStatus(secret.version(), secret.readAt());
  }

  private Source find(SourceName name) {
    return ports.sources().find(name).orElseThrow(() -> new ResourceNotFoundException("Source"));
  }

  private void verify(SourceDefinition definition) {
    endpoints.check(definition.endpoint());
    if (ExtractionSettings.covers(definition.type())) {
      endpoints.check(ExtractionSettings.of(definition).access().endpoint());
    }
    if (EventSettings.covers(definition.type())) {
      EventSettings.of(definition);
      String topic = EventTopic.raw(definition.dataset());
      if (!topics.has(topic)) {
        throw new InvalidSourceException("The contract has no topic " + topic);
      }
    }
    String schedule = definition.schedule();
    if (schedule != null && !ports.calendar().isValid(schedule)) {
      throw new InvalidSourceException("The schedule is a cron expression of five fields");
    }
  }

  private static AuditAction action(SourceDefinition before, SourceDefinition after) {
    if (before.enabled() == after.enabled()) {
      return AuditAction.SOURCE_CHANGED;
    }
    return after.enabled() ? AuditAction.SOURCE_ENABLED : AuditAction.SOURCE_DISABLED;
  }

  private static String target(Source source) {
    return "source/" + source.name().value() + "/" + source.version();
  }
}
