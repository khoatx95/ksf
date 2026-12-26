package com.kbi.etl.application.port.out;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;

/** Counts events by when they came. A topic that does not exist is left out. */
public interface EventBacklog {

  /**
   * How many events of each topic came before the time and were not taken by the group; empty when
   * the group never took any, as its module is off.
   */
  Map<String, Long> waiting(String group, Collection<String> topics, Instant before);

  /** How many events of each topic came since the time. */
  Map<String, Long> since(Collection<String> topics, Instant time);
}
