package com.kbi.etl.application.port.in;

/** Brings the schema registry and Kafka in line with the contract of the topics. */
public interface PrepareTopicsUseCase {

  /** Registers every schema, then creates its topic; does nothing where both exist. */
  void prepare();

  /** Whether all topics were there once. */
  boolean isReady();
}
