package com.kbi.etl.application.service.events;

import com.kbi.etl.application.model.result.Secret;
import com.kbi.etl.application.model.result.Subscription;
import com.kbi.etl.application.port.in.ReceiveMessageUseCase;
import com.kbi.etl.application.service.SourceEndpoints;
import com.kbi.etl.application.service.ports.EventPorts;
import com.kbi.etl.domain.exception.EndpointRefusedException;
import com.kbi.etl.domain.exception.EventsNotStoredException;
import com.kbi.etl.domain.exception.InvalidSourceException;
import com.kbi.etl.domain.exception.SecretUnavailableException;
import com.kbi.etl.domain.model.EventSettings;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceDefinition;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceType;
import java.net.URI;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Takes the messages of MQTT brokers. */
public final class MessageService implements ReceiveMessageUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(MessageService.class);

  private final EventPorts ports;
  private final SourceEndpoints endpoints;
  private final RawEvents events;

  /** Subscribes only to hosts that the operator allows. */
  public MessageService(EventPorts ports, SourceEndpoints endpoints, Clock clock) {
    this.ports = ports;
    this.endpoints = endpoints;
    this.events = new RawEvents(ports, clock);
  }

  @Override
  public List<Subscription> subscriptions() {
    return ports.sources().enabled(SourceType.MQTT).stream()
        .flatMap(source -> subscription(source).stream())
        .toList();
  }

  private Optional<Subscription> subscription(Source source) {
    SourceDefinition definition = source.definition();
    try {
      EventSettings settings = EventSettings.of(definition);
      URI endpoint = Objects.requireNonNull(definition.endpoint());
      endpoints.check(endpoint);
      Secret secret = ports.secrets().read(Objects.requireNonNull(definition.credential()));
      return Optional.of(
          new Subscription(
              source.name(),
              source.version() + "." + secret.version(),
              endpoint,
              Objects.requireNonNull(settings.topicFilter()),
              secret.field("username"),
              secret.field("password")));
    } catch (InvalidSourceException | EndpointRefusedException | SecretUnavailableException e) {
      LOG.atWarn()
          .addKeyValue("source.name", source.name().value())
          .log("a source cannot be subscribed to: {}", e.getMessage());
      return Optional.empty();
    }
  }

  @Override
  public void receive(SourceName name, String body) {
    Source source =
        ports
            .sources()
            .find(name)
            .orElseThrow(() -> new EventsNotStoredException("The source is not known", null));
    events.store(source, EventSettings.of(source.definition()), List.of(body), null);
  }

  @Override
  public void refuse(SourceName source, String reason) {
    ports.metrics().rejected(reason);
    LOG.atWarn()
        .addKeyValue("source.name", source.value())
        .log("a message was dropped: {}", reason);
  }
}
