package com.kbi.etl.application.service.events;

import com.kbi.etl.application.model.command.ReceiveBatchCommand;
import com.kbi.etl.application.model.command.ReceiveWebhookCommand;
import com.kbi.etl.application.model.result.Secret;
import com.kbi.etl.application.port.in.ReceiveEventsUseCase;
import com.kbi.etl.application.service.ports.EventPorts;
import com.kbi.etl.domain.exception.EventsNotStoredException;
import com.kbi.etl.domain.exception.InvalidRequestException;
import com.kbi.etl.domain.exception.RateLimitedException;
import com.kbi.etl.domain.exception.SecretMissingException;
import com.kbi.etl.domain.exception.SecretUnavailableException;
import com.kbi.etl.domain.exception.SenderRefusedException;
import com.kbi.etl.domain.model.EventSettings;
import com.kbi.etl.domain.model.SecretReference;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceType;
import com.kbi.etl.domain.model.WebhookSignature;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Takes events of known senders and stores them unchanged before they are acknowledged. */
public final class EventService implements ReceiveEventsUseCase {

  private static final int MAX_BATCH = 1000;

  private final EventPorts ports;
  private final RawEvents events;
  private final Clock clock;

  /** Stores events with the ports. */
  public EventService(EventPorts ports, Clock clock) {
    this.ports = ports;
    this.events = new RawEvents(ports, clock);
    this.clock = clock;
  }

  @Override
  public void receiveWebhook(ReceiveWebhookCommand command) {
    Source source = sender(command.source(), SourceType.WEBHOOK);
    if (!isSigned(command, credential(source).field("signing_key"))) {
      throw refused(null);
    }
    EventSettings settings = admitted(source);
    events.store(source, settings, List.of(command.body()), command.signature().id());
  }

  @Override
  public int receiveBatch(ReceiveBatchCommand command) {
    Source source = sender(command.source(), SourceType.CLICKSTREAM);
    byte[] expected = bytes(credential(source).field("key"));
    if (!MessageDigest.isEqual(expected, bytes(command.key()))) {
      throw refused(null);
    }
    EventSettings settings = admitted(source);
    List<String> batch = split(command.body());
    events.store(source, settings, batch, null);
    return batch.size();
  }

  private boolean isSigned(ReceiveWebhookCommand command, String key) {
    try {
      WebhookSignature signature = command.signature();
      String expected = ports.signatures().sign(signature.signedText(command.body()), key);
      return signature.isCurrent(clock.instant()) && signature.contains(expected);
    } catch (IllegalArgumentException e) {
      ports.metrics().rejected("unavailable");
      throw new EventsNotStoredException("The signing key in Vault is not base64", e);
    }
  }

  private Source sender(String name, SourceType type) {
    if (!SourceName.isValid(name)) {
      throw refused(null);
    }
    return ports
        .sources()
        .find(new SourceName(name))
        .filter(source -> source.definition().type() == type && source.definition().enabled())
        .orElseThrow(() -> refused(null));
  }

  private Secret credential(Source source) {
    SecretReference reference = source.definition().credential();
    if (reference == null) {
      throw refused(null);
    }
    try {
      return ports.secrets().read(reference);
    } catch (SecretMissingException e) {
      // Nobody can prove to be a sender whose key was never stored.
      throw refused(e);
    } catch (SecretUnavailableException e) {
      ports.metrics().rejected("unavailable");
      throw new EventsNotStoredException("The credentials cannot be read", e);
    }
  }

  /** Limits known senders only, so nobody else can use up their rate (FR-007). */
  private EventSettings admitted(Source source) {
    EventSettings settings = EventSettings.of(source.definition());
    Duration wait = ports.rates().take(source.name().value(), settings.requestsPerMinute());
    if (wait.isPositive()) {
      ports.metrics().rejected("rate_limited");
      throw new RateLimitedException(wait);
    }
    return settings;
  }

  private List<String> split(String body) {
    List<String> batch;
    try {
      batch = ports.documents().split(body);
    } catch (InvalidRequestException e) {
      ports.metrics().rejected("invalid");
      throw e;
    }
    if (batch.isEmpty() || batch.size() > MAX_BATCH) {
      ports.metrics().rejected("invalid");
      throw new InvalidRequestException("INVALID_BATCH", "A batch holds 1 to 1000 events");
    }
    return batch;
  }

  private SenderRefusedException refused(@Nullable Throwable cause) {
    ports.metrics().rejected("unauthenticated");
    return new SenderRefusedException(cause);
  }

  private static byte[] bytes(String text) {
    return text.getBytes(StandardCharsets.UTF_8);
  }
}
