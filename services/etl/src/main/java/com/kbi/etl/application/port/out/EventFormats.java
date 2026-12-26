package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.CloudEvent;
import java.util.List;
import java.util.Optional;

/** Reads and writes the JSON of events. */
public interface EventFormats {

  /** Reads an event; refuses what is no JSON object. */
  EventDocument read(String body, List<String> timeFields);

  /** One event that was read. */
  interface EventDocument {

    /** The places that hold no time with an offset. */
    List<String> invalidTimes();

    /** The text of a simple value. */
    Optional<String> value(String pointer);

    /** Adds the data of a clean event as a field. */
    void add(String field, String cleanEvent);

    /** The event as a CloudEvent, with all times in UTC. */
    String cleaned(CloudEvent attributes);
  }
}
