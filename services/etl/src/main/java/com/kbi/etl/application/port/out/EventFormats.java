package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.CloudEvent;
import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.application.model.result.RowChange;
import java.util.List;
import java.util.Optional;

/** Reads and writes the JSON of events. */
public interface EventFormats {

  /** Reads an event; refuses what is no JSON object. */
  EventDocument read(String body, EventDataset dataset);

  /** One event that was read. */
  interface EventDocument {

    /** The places that hold no time with an offset. */
    List<String> invalidTimes();

    /** The text of a simple value. */
    Optional<String> value(String pointer);

    /** What happened to the row, when the event is a change of one. */
    Optional<RowChange> change();

    /** Adds the data of a clean event as a field. */
    void add(String field, String cleanEvent);

    /** The event itself, or for a change the row, with all times in UTC. */
    String data();

    /** The event as a CloudEvent, with all times in UTC. */
    String cleaned(CloudEvent attributes);
  }
}
