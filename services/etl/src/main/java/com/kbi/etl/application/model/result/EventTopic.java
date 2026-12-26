package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.DatasetName;
import java.util.Map;

/**
 * A topic as the contract describes it.
 *
 * @param schema the JSON Schema of its messages
 * @param settings settings of the topic in Kafka, such as how long it keeps messages
 */
public record EventTopic(String name, String schema, int partitions, Map<String, String> settings) {

  /** Copies the settings. */
  public EventTopic {
    settings = Map.copyOf(settings);
  }

  /** The topic that keeps the events of a dataset as they were received (PRD-018 FR-005). */
  public static String raw(DatasetName dataset) {
    return "etl.raw-" + dataset.value() + ".v1";
  }
}
