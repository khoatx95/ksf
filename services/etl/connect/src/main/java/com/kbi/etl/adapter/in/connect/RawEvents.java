package com.kbi.etl.adapter.in.connect;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.kafka.common.config.ConfigDef;
import org.apache.kafka.common.config.ConfigException;
import org.apache.kafka.connect.data.Field;
import org.apache.kafka.connect.data.Schema;
import org.apache.kafka.connect.data.Struct;
import org.apache.kafka.connect.header.ConnectHeaders;
import org.apache.kafka.connect.header.Header;
import org.apache.kafka.connect.header.Headers;
import org.apache.kafka.connect.source.SourceRecord;
import org.apache.kafka.connect.transforms.Transformation;
import org.jspecify.annotations.Nullable;

/**
 * Gives a record of a connector the form of a raw event: the topic of its dataset, its key as text,
 * and the headers {@code source} and {@code event-id}. The value stays as it is. What a partner
 * sent in headers is dropped, except its event ID.
 *
 * <p>The ID is the place of the event in its source, so an event that a connector reads again after
 * a crash has the same one.
 */
public final class RawEvents implements Transformation<SourceRecord> {

  private static final String EVENT_ID = "event-id";
  private static final String KINESIS = "CamelHeader.CamelAwsKinesis";
  private static final ConfigDef SETTINGS =
      new ConfigDef()
          .define("source", ConfigDef.Type.STRING, ConfigDef.Importance.HIGH, "Name of the source.")
          .define(
              "topics",
              ConfigDef.Type.LIST,
              ConfigDef.Importance.HIGH,
              "The topic for each topic that the connector names, as from=to.");

  private final Map<String, String> topics = new HashMap<>();
  private byte[] source = {};

  @Override
  public void configure(Map<String, ?> settings) {
    Map<String, Object> parsed = SETTINGS.parse(settings);
    source = bytes(parsed.get("source"));
    topics.clear();
    for (Object entry : (List<?>) Objects.requireNonNull(parsed.get("topics"))) {
      String[] pair = entry.toString().split("=", 2);
      if (pair.length != 2) {
        throw new ConfigException("topics", entry, "is not from=to");
      }
      topics.put(pair[0], pair[1]);
    }
  }

  @Override
  public @Nullable SourceRecord apply(SourceRecord event) {
    String topic = topics.get(event.topic());
    if (topic == null) {
      // The heartbeats of a connector, whose key is no text.
      return event.newRecord(
          event.topic(), null, null, null, event.valueSchema(), event.value(), event.timestamp());
    }
    if (event.value() == null) {
      return null;
    }
    String key = text(event.key());
    if (key == null) {
      key = header(event, KINESIS + "PartitionKey");
    }
    String id = id(event, key);
    Headers headers = new ConnectHeaders();
    headers.addBytes("source", source);
    headers.addBytes("received-at", bytes(Instant.now()));
    if (id != null) {
      headers.addBytes(EVENT_ID, bytes(id));
    }
    String ordering = key == null ? id : key;
    // No partition: a partner can have more of them than the topic here, and the key decides.
    return event.newRecord(
        topic,
        null,
        ordering == null ? null : Schema.BYTES_SCHEMA,
        ordering == null ? null : bytes(ordering),
        event.valueSchema(),
        event.value(),
        event.timestamp(),
        headers);
  }

  private static @Nullable String id(SourceRecord event, @Nullable String key) {
    if (event.value() instanceof Struct change && change.schema().field("source") != null) {
      return place(change.getStruct("source")) + "-" + change.getString("op") + "-" + key;
    }
    String given = header(event, EVENT_ID);
    if (given != null) {
      return given;
    }
    String sequenceNumber = header(event, KINESIS + "SequenceNumber");
    if (sequenceNumber != null) {
      // Only unique in its shard.
      return header(event, KINESIS + "ShardId") + "-" + sequenceNumber;
    }
    Object partition = event.sourcePartition().get("partition");
    Object offset = event.sourceOffset().get("offset");
    return partition == null || offset == null ? null : partition + "-" + offset;
  }

  private static @Nullable String header(SourceRecord event, String name) {
    Header header = event.headers().lastWithName(name);
    return header == null ? null : text(header.value());
  }

  /**
   * The place of a change in the log of its database: several rows of one statement can share it.
   */
  private static String place(Struct source) {
    return List.of("lsn", "file", "pos", "row").stream()
        .filter(name -> source.schema().field(name) != null)
        .map(name -> String.valueOf(source.get(name)))
        .collect(Collectors.joining(":"));
  }

  private static @Nullable String text(@Nullable Object value) {
    return switch (value) {
      case null -> null;
      case byte[] bytes -> new String(bytes, StandardCharsets.UTF_8);
      case Struct columns ->
          columns.schema().fields().stream()
              .map((Field field) -> String.valueOf(columns.get(field)))
              .collect(Collectors.joining("/"));
      default -> value.toString();
    };
  }

  private static byte[] bytes(@Nullable Object text) {
    return String.valueOf(text).getBytes(StandardCharsets.UTF_8);
  }

  @Override
  public ConfigDef config() {
    return SETTINGS;
  }

  @Override
  public void close() {
    // Holds nothing.
  }
}
