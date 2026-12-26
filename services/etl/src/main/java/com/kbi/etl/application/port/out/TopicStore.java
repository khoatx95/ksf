package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.EventTopic;

/** Creates topics in Kafka. */
public interface TopicStore {

  /** Creates the topic, or brings its settings in line. */
  void create(EventTopic topic);
}
