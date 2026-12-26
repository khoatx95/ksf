package com.kbi.etl.adapter.in.messaging;

import com.kbi.etl.application.model.command.WarehouseEvent;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.port.in.LoadCleanEventsUseCase;
import com.kbi.etl.domain.model.DatasetName;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.listener.BatchMessageListener;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Gives the clean events of all datasets to the warehouse, in the batches that Kafka gives. */
public final class CleanTopicReader implements BatchMessageListener<String, String> {

  private static final Logger LOG = LoggerFactory.getLogger(CleanTopicReader.class);
  private static final String SOURCES = "/etl/sources/";

  private final LoadCleanEventsUseCase warehouse;
  private final JsonMapper json;
  private final Map<String, DatasetName> datasets;

  /** Loads with the use case. */
  public CleanTopicReader(LoadCleanEventsUseCase warehouse, JsonMapper json) {
    this.warehouse = warehouse;
    this.json = json;
    this.datasets =
        warehouse.datasets().stream()
            .collect(Collectors.toMap(EventTopic::clean, dataset -> dataset));
  }

  /** The topics that it reads. */
  public Set<String> topics() {
    return datasets.keySet();
  }

  @Override
  public void onMessage(List<ConsumerRecord<String, String>> messages) {
    warehouse.load(messages.stream().map(this::event).flatMap(Optional::stream).toList());
  }

  /** The event of a message; empty for one that the stream processor cannot have written. */
  private Optional<WarehouseEvent> event(ConsumerRecord<String, String> message) {
    if (message.value() == null) {
      return Optional.empty();
    }
    try {
      JsonNode event = json.readTree(message.value());
      String source = event.required("source").asString();
      return Optional.of(
          new WarehouseEvent(
              Objects.requireNonNull(datasets.get(message.topic())),
              source.startsWith(SOURCES) ? source.substring(SOURCES.length()) : source,
              event.required("id").asString(),
              Instant.parse(event.required("time").asString()),
              event.required("data").toString()));
    } catch (JacksonException | IllegalArgumentException | DateTimeParseException e) {
      LOG.atError()
          .addKeyValue("topic.name", message.topic())
          .addKeyValue("topic.offset", message.offset())
          .log("a clean event is not valid and is left out: {}", e.getClass().getSimpleName());
      return Optional.empty();
    }
  }
}
