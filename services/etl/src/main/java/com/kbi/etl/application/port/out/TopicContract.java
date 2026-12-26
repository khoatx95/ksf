package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.application.model.result.EventTopic;
import java.util.List;

/** The topics that the contract describes. */
public interface TopicContract {

  /** All topics. */
  List<EventTopic> topics();

  /** The datasets whose raw events the contract describes. */
  List<EventDataset> datasets();

  /** Whether the contract has the topic. */
  boolean has(String topic);
}
