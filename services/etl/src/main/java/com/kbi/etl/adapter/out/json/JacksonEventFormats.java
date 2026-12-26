package com.kbi.etl.adapter.out.json;

import com.kbi.etl.application.model.result.CloudEvent;
import com.kbi.etl.application.port.out.EventFormats;
import com.kbi.etl.domain.exception.InvalidEventException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.cfg.JsonNodeFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Reads events and writes clean ones with Jackson. */
public final class JacksonEventFormats implements EventFormats {

  /** Numbers keep all their digits, and a name that occurs twice makes an event ambiguous. */
  private final JsonMapper json =
      JsonMapper.builder(
              JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
          .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
          .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
          .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
          .build();

  @Override
  public EventDocument read(String body, List<String> timeFields) {
    JsonNode tree;
    try {
      tree = json.readTree(body);
    } catch (JacksonException e) {
      // The message of the library can hold parts of the event.
      throw new InvalidEventException("NOT_JSON", "The event is no JSON, or repeats a field", e);
    }
    if (!(tree instanceof ObjectNode event)) {
      throw new InvalidEventException("NOT_JSON", "The event is no JSON object", null);
    }
    return new Document(json, event, timeFields);
  }

  private record Document(JsonMapper json, ObjectNode event, List<String> timeFields)
      implements EventDocument {

    @Override
    public List<String> invalidTimes() {
      return timeFields.stream()
          .filter(field -> value(field).filter(text -> utc(text).isEmpty()).isPresent())
          .map(field -> "date-time at " + field)
          .toList();
    }

    private static Optional<String> utc(String time) {
      try {
        return Optional.of(OffsetDateTime.parse(time).toInstant().toString());
      } catch (DateTimeParseException e) {
        return Optional.empty();
      }
    }

    @Override
    public Optional<String> value(String pointer) {
      JsonNode node = event.at(pointer);
      return node.isValueNode() && !node.isNull() ? Optional.of(node.asString()) : Optional.empty();
    }

    @Override
    public void add(String field, String cleanEvent) {
      event.set(field, json.readTree(cleanEvent).required("data"));
    }

    @Override
    public String cleaned(CloudEvent attributes) {
      for (String field : timeFields) {
        int name = field.lastIndexOf('/');
        value(field)
            .flatMap(Document::utc)
            .ifPresent(time ->
                ((ObjectNode) event.at(field.substring(0, name)))
                    .put(field.substring(name + 1), time));
      }
      ObjectNode clean = json.createObjectNode();
      clean.put("specversion", "1.0");
      clean.put("id", attributes.id());
      clean.put("source", attributes.source());
      clean.put("type", attributes.type());
      String subject = attributes.subject();
      if (subject != null) {
        clean.put("subject", subject);
      }
      clean.put("time", attributes.time().toString());
      clean.put("datacontenttype", "application/json");
      clean.set("data", event);
      return json.writeValueAsString(clean);
    }
  }
}
