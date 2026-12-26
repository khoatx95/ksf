package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.EventTopic;

/** Keeps the schema of each topic for its readers (PRD-018 FR-006). */
public interface SchemaRegistry {

  /** Adds the schema unless its text is there already, and returns its version. */
  String register(EventTopic topic);
}
