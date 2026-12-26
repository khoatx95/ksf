package com.kbi.etl.adapter.in.streaming;

import com.kbi.etl.application.model.command.ReceivedEvent;
import com.kbi.etl.application.model.result.CleanResult;
import com.kbi.etl.application.port.in.CleanEventUseCase;
import com.kbi.etl.domain.model.DatasetName;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.streams.processor.api.Processor;
import org.apache.kafka.streams.processor.api.ProcessorContext;
import org.apache.kafka.streams.processor.api.Record;
import org.apache.kafka.streams.processor.api.RecordMetadata;
import org.apache.kafka.streams.state.KeyValueStore;
import org.apache.kafka.streams.state.WindowStore;
import org.apache.kafka.streams.state.WindowStoreIterator;
import org.jspecify.annotations.Nullable;

/** Passes each raw event to the use case and its result to the topic where it belongs. */
final class CleaningProcessor implements Processor<byte[], byte[], byte[], byte[]> {

  static final String CLEAN = "to-clean-";
  static final String DEAD = "to-dead-";

  private static final byte[] SEEN = {1};

  private final DatasetName dataset;
  private final CleanEventUseCase cleaner;
  private @Nullable ProcessorContext<byte[], byte[]> current;
  private @Nullable WindowStore<String, byte[]> processed;

  CleaningProcessor(DatasetName dataset, CleanEventUseCase cleaner) {
    this.dataset = dataset;
    this.cleaner = cleaner;
  }

  @Override
  public void init(ProcessorContext<byte[], byte[]> context) {
    current = context;
    processed = context.getStateStore(EventTopology.processedStore(dataset));
  }

  @Override
  public void process(Record<byte[], byte[]> message) {
    ProcessorContext<byte[], byte[]> context = Objects.requireNonNull(current);
    RecordMetadata place = context.recordMetadata().orElseThrow();
    Headers headers = message.headers();
    Instant sentAt = Instant.ofEpochMilli(message.timestamp());
    ReceivedEvent event =
        new ReceivedEvent(
            dataset,
            place.partition(),
            place.offset(),
            text(message.key()),
            text(message.value()),
            header(headers, "source"),
            header(headers, "event-id"),
            time(header(headers, "received-at"), sentAt));
    CleanResult result =
        cleaner.clean(event, (source, id) -> isNew(source, id, sentAt), this::reference);
    switch (result) {
      case CleanResult.Cleaned clean ->
          context.forward(
              message
                  .withValue(clean.event().getBytes(StandardCharsets.UTF_8))
                  .withHeaders(
                      with(
                          headers,
                          Map.of(
                              "content-type",
                              "application/cloudevents+json",
                              "schema-version",
                              clean.schemaVersion()))),
              CLEAN + dataset.value());
      case CleanResult.Repeated ignored -> {
        // The first one is in the clean topic.
      }
      case CleanResult.Refused refused ->
          context.forward(
              message
                  .withTimestamp(context.currentSystemTimeMs())
                  .withHeaders(with(headers, error(refused, place))),
              DEAD + dataset.value());
    }
  }

  private static Map<String, String> error(CleanResult.Refused refused, RecordMetadata place) {
    return Map.of(
        "error-code",
        refused.code(),
        "error-message",
        refused.message(),
        "source-topic",
        place.topic(),
        "source-partition",
        Integer.toString(place.partition()),
        "source-offset",
        Long.toString(place.offset()),
        "schema-version",
        refused.schemaVersion());
  }

  private static Headers with(Headers headers, Map<String, String> more) {
    Headers all = new RecordHeaders(headers);
    more.forEach((name, value) -> all.add(name, value.getBytes(StandardCharsets.UTF_8)));
    return all;
  }

  private boolean isNew(String source, String id, Instant at) {
    WindowStore<String, byte[]> store = Objects.requireNonNull(processed);
    String key = source + "/" + id;
    Duration window = EventTopology.WINDOW;
    try (WindowStoreIterator<byte[]> seen = store.fetch(key, at.minus(window), at.plus(window))) {
      if (seen.hasNext()) {
        return false;
      }
    }
    store.put(key, SEEN, at.toEpochMilli());
    return true;
  }

  private Optional<String> reference(DatasetName from, String key) {
    KeyValueStore<String, byte[]> store =
        Objects.requireNonNull(current).getStateStore(EventTopology.referenceStore(from));
    return Optional.ofNullable(store.get(key))
        .map(value -> new String(value, StandardCharsets.UTF_8));
  }

  private static @Nullable String header(Headers headers, String name) {
    Header header = headers.lastHeader(name);
    return header == null ? null : text(header.value());
  }

  private static Instant time(@Nullable String text, Instant otherwise) {
    try {
      return text == null ? otherwise : Instant.parse(text);
    } catch (DateTimeParseException e) {
      return otherwise;
    }
  }

  private static @Nullable String text(byte @Nullable [] bytes) {
    if (bytes == null) {
      return null;
    }
    try {
      return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    } catch (CharacterCodingException e) {
      return null;
    }
  }
}
