package com.kbi.etl.adapter.in.scheduling;

import com.kbi.etl.application.port.in.PrepareTopicsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Prepares the topics at the start and again now and then, as Kafka or the registry may be away.
 */
public class TopicPreparer {

  private static final Logger LOG = LoggerFactory.getLogger(TopicPreparer.class);

  private final PrepareTopicsUseCase topics;

  /** Prepares the topics with the use case. */
  public TopicPreparer(PrepareTopicsUseCase topics) {
    this.topics = topics;
  }

  /** Until it works, events of a new topic are answered 503. */
  @Scheduled(fixedDelayString = "${etl.ingestion.topic-interval}")
  public void prepare() {
    try {
      topics.prepare();
    } catch (RuntimeException e) {
      LOG.warn("The topics cannot be prepared: {}", e.getMessage());
    }
  }
}
