package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.RawEvent;
import java.util.List;

/** Keeps events durably, in the order of each key. */
public interface EventLog {

  /**
   * Stores the events; returns once all in-sync replicas have them. Fails with an {@code
   * EventsNotStoredException} when one of them is not confirmed in time.
   */
  void append(List<RawEvent> events);
}
