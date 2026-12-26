package com.kbi.etl.application.service.events;

import com.kbi.etl.application.model.result.EventFields;
import com.kbi.etl.application.model.result.RawEvent;
import com.kbi.etl.application.service.ports.EventPorts;
import com.kbi.etl.domain.exception.EventsNotStoredException;
import com.kbi.etl.domain.model.EventSettings;
import com.kbi.etl.domain.model.Source;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Adds to events what the ingestion knows about them, and stores them. */
final class RawEvents {

  private final EventPorts ports;
  private final Clock clock;

  RawEvents(EventPorts ports, Clock clock) {
    this.ports = ports;
    this.clock = clock;
  }

  /** Stores the events; {@code id} is the ID that came beside a single event. */
  void store(Source source, EventSettings settings, List<String> bodies, @Nullable String id) {
    Instant now = clock.instant();
    String trace = ports.traces().currentTraceId();
    List<RawEvent> events = new ArrayList<>(bodies.size());
    for (String body : bodies) {
      EventFields fields = ports.documents().read(body, settings.orderingKey(), settings.eventId());
      String eventId = id == null ? fields.id() : id;
      events.add(
          new RawEvent(
              source.definition().dataset(),
              source.name(),
              // Without a key, the ID keeps events that are sent twice in one partition (PRD-019).
              fields.key() == null ? eventId : fields.key(),
              eventId,
              body,
              now,
              trace));
    }
    try {
      ports.log().append(events);
    } catch (EventsNotStoredException e) {
      ports.metrics().rejected("unavailable");
      throw e;
    }
    ports.metrics().received(source.name(), events.size());
  }
}
