package com.kbi.etl.adapter.out.json;

import com.kbi.etl.application.model.result.EventFields;
import com.kbi.etl.application.port.out.EventDocuments;
import com.kbi.etl.domain.exception.InvalidRequestException;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Cuts batches into events without changing a character of them. */
public final class JacksonEventDocuments implements EventDocuments {

  /** A longer value identifies nothing, and has no place in a key or a header. */
  private static final int MAX_VALUE = 256;

  private static final String NO_LIST = "INVALID_BATCH";
  private static final String NOT_A_LIST = "The body is not a JSON list of objects";

  private final JsonMapper json;

  /** Reads with the mapper's limits on depth and length. */
  public JacksonEventDocuments(JsonMapper json) {
    this.json = json;
  }

  @Override
  public List<String> split(String batch) {
    List<String> events = new ArrayList<>();
    try (JsonParser parser = json.createParser(batch)) {
      if (parser.nextToken() != JsonToken.START_ARRAY) {
        throw invalid();
      }
      while (parser.nextToken() == JsonToken.START_OBJECT) {
        int start = Math.toIntExact(parser.currentTokenLocation().getCharOffset());
        parser.skipChildren();
        events.add(
            batch.substring(start, Math.toIntExact(parser.currentLocation().getCharOffset())));
      }
      if (parser.currentToken() != JsonToken.END_ARRAY || parser.nextToken() != null) {
        throw invalid();
      }
    } catch (JacksonException e) {
      throw new InvalidRequestException(NO_LIST, NOT_A_LIST, e);
    }
    return events;
  }

  private static InvalidRequestException invalid() {
    return new InvalidRequestException(NO_LIST, NOT_A_LIST);
  }

  @Override
  public EventFields read(String event, @Nullable String keyPointer, String idPointer) {
    JsonNode tree;
    try {
      tree = json.readTree(event);
    } catch (JacksonException e) {
      // Kept all the same: the stream processor sets it aside with its error (PRD-019).
      return new EventFields(null, null);
    }
    return new EventFields(
        keyPointer == null ? null : value(tree, keyPointer), value(tree, idPointer));
  }

  private static @Nullable String value(JsonNode tree, String pointer) {
    JsonNode node = tree.at(pointer);
    if (!node.isValueNode() || node.isNull()) {
      return null;
    }
    String text = node.asString();
    return text.isEmpty() || text.length() > MAX_VALUE ? null : text;
  }
}
