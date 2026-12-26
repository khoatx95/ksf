package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidSourceException;
import org.jspecify.annotations.Nullable;

/**
 * How events of a source that calls this service, or publishes to a broker, are taken (PRD-018).
 *
 * @param requestsPerMinute the most requests that the source may send in a minute
 * @param orderingKey where an event holds the value whose events stay in order; absent when none
 * @param eventId where an event holds the ID that its sender gave it
 * @param topicFilter the MQTT topics to subscribe to; absent for other sources
 */
public record EventSettings(
    int requestsPerMinute,
    @Nullable String orderingKey,
    String eventId,
    @Nullable String topicFilter) {

  /** The rate that PRD-018 sets for a client key. */
  static final int DEFAULT_RATE = 600;

  private static final int MAX_RATE = 60_000;
  private static final int MAX_FILTER = 1000;

  /** Whether sources of this type bring events. */
  public static boolean covers(SourceType type) {
    return type == SourceType.WEBHOOK || type == SourceType.CLICKSTREAM || type == SourceType.MQTT;
  }

  /** Reads the options; refuses values that the ingestion could not use. */
  public static EventSettings of(SourceDefinition source) {
    String filter = source.option("mqtt.topic").orElse(null);
    if ((source.type() == SourceType.MQTT) != (filter != null)) {
      throw new InvalidSourceException("The option mqtt.topic belongs to an MQTT source");
    }
    if (filter != null && (filter.isBlank() || filter.length() > MAX_FILTER)) {
      throw new InvalidSourceException("The option mqtt.topic is a topic filter");
    }
    if (source.credential() == null) {
      throw new InvalidSourceException("A source of events needs a credential path");
    }
    return new EventSettings(
        SourceOptions.number(source, "rate.per-minute", DEFAULT_RATE, MAX_RATE),
        pointer(source.orderingKey()),
        SourceOptions.pointer(source, "id.field").orElse("/id"),
        filter);
  }

  /** An ordering key is a JSON pointer, or the name of a field at the top. */
  private static @Nullable String pointer(@Nullable String field) {
    if (field == null || field.startsWith("/")) {
      return field;
    }
    return "/" + field.replace("~", "~0").replace("/", "~1");
  }
}
