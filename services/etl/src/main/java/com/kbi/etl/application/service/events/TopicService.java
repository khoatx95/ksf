package com.kbi.etl.application.service.events;

import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.port.in.PrepareTopicsUseCase;
import com.kbi.etl.application.port.out.SchemaRegistry;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.port.out.TopicStore;

/** Prepares the topics of the contract. A topic never exists before its schema (FR-006). */
public final class TopicService implements PrepareTopicsUseCase {

  private final TopicContract contract;
  private final SchemaRegistry schemas;
  private final TopicStore topics;
  private final SchemaVersions versions;
  private volatile boolean ready;

  /** Prepares the topics of the contract. */
  public TopicService(
      TopicContract contract, SchemaRegistry schemas, TopicStore topics, SchemaVersions versions) {
    this.contract = contract;
    this.schemas = schemas;
    this.topics = topics;
    this.versions = versions;
  }

  @Override
  public void prepare() {
    for (EventTopic topic : contract.topics()) {
      versions.put(topic.name(), schemas.register(topic));
      topics.create(topic);
    }
    ready = true;
  }

  @Override
  public boolean isReady() {
    return ready;
  }
}
