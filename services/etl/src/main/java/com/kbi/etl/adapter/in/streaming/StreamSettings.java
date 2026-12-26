package com.kbi.etl.adapter.in.streaming;

import java.util.Map;

/**
 * How the processor runs.
 *
 * @param client settings of the clients of Kafka, with the addresses of the brokers
 * @param stateDirectory where it keeps the IDs of the last 24 hours; Kafka has a copy
 * @param threads how many partitions it works on at the same time
 * @param replicas on how many brokers the copy is kept
 */
public record StreamSettings(
    Map<String, Object> client, String stateDirectory, int threads, int replicas) {

  /** Copies the settings. */
  public StreamSettings {
    client = Map.copyOf(client);
  }
}
