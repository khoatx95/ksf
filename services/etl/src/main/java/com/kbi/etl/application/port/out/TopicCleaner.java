package com.kbi.etl.application.port.out;

import java.time.Instant;
import java.util.Collection;

/** Removes events from topics. A topic that does not exist has none. */
public interface TopicCleaner {

  /** How many events came before the time; removes them if asked to. */
  long expire(String topic, Instant before, boolean isDeleting);

  /** Whether one of the topics still has an event from before the time. */
  boolean hasOlder(Collection<String> topics, Instant time);

  /** Removes the whole topic, which its contract makes again if it still names it. */
  void drop(String topic);
}
