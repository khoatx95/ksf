package com.kbi.etl.application.service.events;

import com.kbi.etl.application.model.command.ReceivedEvent;
import com.kbi.etl.application.model.result.CleanResult;
import com.kbi.etl.application.model.result.CloudEvent;
import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.port.in.CleanEventUseCase;
import com.kbi.etl.application.port.out.EventFormats.EventDocument;
import com.kbi.etl.application.service.ports.StreamPorts;
import com.kbi.etl.domain.exception.InvalidEventException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Enrichment;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Validates, deduplicates, enriches and normalizes raw events (PRD-019). */
public final class EventCleaner implements CleanEventUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(EventCleaner.class);

  /** Leaves room for key and headers below the 2 MB of a clean topic. */
  private static final int MAX_BYTES = 2_000_000;

  private final StreamPorts ports;
  private final SchemaVersions versions;
  private final Clock clock;
  private final Map<DatasetName, EventRules> rules;

  /** Cleans the events of all datasets of the contract. */
  public EventCleaner(StreamPorts ports, SchemaVersions versions, Clock clock) {
    this.ports = ports;
    this.versions = versions;
    this.clock = clock;
    this.rules =
        ports.contract().datasets().stream()
            .collect(
                Collectors.toMap(
                    EventDataset::name,
                    dataset -> new EventRules(dataset, ports.formats(), ports.checks())));
  }

  @Override
  public List<EventDataset> datasets() {
    return ports.contract().datasets();
  }

  @Override
  public CleanResult clean(
      ReceivedEvent event,
      BiPredicate<String, String> remember,
      BiFunction<DatasetName, String, Optional<String>> references) {
    DatasetName dataset = event.dataset();
    String version = versions.of(EventTopic.raw(dataset));
    CleanResult result;
    try {
      EventRules rule = Objects.requireNonNull(rules.get(dataset));
      result = cleaned(event, rule, remember, references, version);
    } catch (InvalidEventException e) {
      result = new CleanResult.Refused(e.code(), String.valueOf(e.getMessage()), version);
    } catch (RuntimeException e) {
      LOG.error("An event of {} could not be processed", dataset.value(), e);
      result = new CleanResult.Refused("PROCESSING_FAILED", e.getClass().getSimpleName(), version);
    }
    count(event, result);
    return result;
  }

  private void count(ReceivedEvent event, CleanResult result) {
    DatasetName dataset = event.dataset();
    switch (result) {
      case CleanResult.Cleaned ignored ->
          ports.metrics().processed(dataset, Duration.between(event.receivedAt(), clock.instant()));
      case CleanResult.Repeated ignored -> ports.metrics().repeated(dataset);
      case CleanResult.Refused refused -> ports.metrics().deadLettered(dataset, refused.code());
    }
  }

  private CleanResult cleaned(
      ReceivedEvent event,
      EventRules rule,
      BiPredicate<String, String> remember,
      BiFunction<DatasetName, String, Optional<String>> references,
      String version) {
    String source = event.source();
    if (source == null) {
      throw new InvalidEventException("NO_SOURCE", "The event does not name its source", null);
    }
    EventDocument document = rule.read(event.key(), event.body());
    String id = event.id();
    enrich(document, rule.dataset(), references);
    String clean =
        document.cleaned(
            new CloudEvent(
                id == null ? event.partition() + "-" + event.offset() : id,
                "/etl/sources/" + source,
                EventTopic.type(EventTopic.clean(event.dataset())),
                event.key(),
                event.receivedAt()));
    if (clean.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
      throw new InvalidEventException("TOO_LARGE", "The clean event is larger than 2 MB", null);
    }
    // Only the ID of an event that is clean counts, so a corrected one with the same ID is taken.
    if (id != null && !remember.test(source, id)) {
      return new CleanResult.Repeated();
    }
    document
        .change()
        .ifPresent(change ->
            ports
                .metrics()
                .changed(
                    event.dataset(),
                    change.operation(),
                    Duration.between(change.changedAt(), clock.instant())));
    return new CleanResult.Cleaned(clean, version);
  }

  /** An event whose reference is not there yet goes on without it: waiting would hold up others. */
  private void enrich(
      EventDocument document,
      EventDataset dataset,
      BiFunction<DatasetName, String, Optional<String>> references) {
    Enrichment enrichment = dataset.enrichment();
    if (enrichment == null) {
      return;
    }
    Optional<String> key = document.value(enrichment.keyPointer());
    if (key.isEmpty()) {
      return;
    }
    references
        .apply(enrichment.dataset(), key.get())
        .ifPresentOrElse(
            record -> document.add(enrichment.field(), record),
            () -> ports.metrics().referenceMissing(dataset.name()));
  }
}
