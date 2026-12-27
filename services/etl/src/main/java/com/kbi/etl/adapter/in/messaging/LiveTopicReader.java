package com.kbi.etl.adapter.in.messaging;

import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.port.in.CountLiveEventsUseCase;
import com.kbi.etl.domain.model.DatasetName;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.listener.MessageListener;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Reads the clean topics for the live boards. */
public final class LiveTopicReader implements MessageListener<String, String> {

  private final CountLiveEventsUseCase boards;
  private final JsonMapper json;
  private final Map<String, DatasetName> datasets;

  /** Counts with the use case. */
  public LiveTopicReader(CountLiveEventsUseCase boards, JsonMapper json) {
    this.boards = boards;
    this.json = json;
    this.datasets =
        boards.datasets().stream().collect(Collectors.toMap(EventTopic::clean, dataset -> dataset));
  }

  /** The topics that it reads. */
  public Set<String> topics() {
    return datasets.keySet();
  }

  @Override
  public void onMessage(ConsumerRecord<String, String> message) {
    if (message.value() == null) {
      return;
    }
    boards.count(Objects.requireNonNull(datasets.get(message.topic())), receivedAt(message));
  }

  /** When the platform received the event; for one without a time, when it became clean. */
  private Instant receivedAt(ConsumerRecord<String, String> message) {
    try {
      return Instant.parse(json.readTree(message.value()).required("time").asString());
    } catch (JacksonException | IllegalArgumentException | DateTimeParseException e) {
      return Instant.ofEpochMilli(message.timestamp());
    }
  }
}
