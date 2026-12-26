package com.kbi.etl.application.service.events;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The version in the schema registry of the schema of each topic, known once it is registered. */
public final class SchemaVersions {

  private final Map<String, String> versions = new ConcurrentHashMap<>();

  void put(String topic, String version) {
    versions.put(topic, version);
  }

  String of(String topic) {
    return versions.getOrDefault(topic, "unknown");
  }
}
