package com.kbi.etl.adapter.out.client;

import com.kbi.etl.application.model.result.SourceRecord;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.ExtractionSettings;
import com.kbi.etl.domain.model.PersonalData;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Finds the records in an answer and takes the personal data out of them (PRD-017 FR-008). */
final class RecordTree {

  private static final String EACH = "*";

  private final JsonMapper json;

  /** Reads with a mapper that keeps numbers exactly as the source wrote them. */
  RecordTree(JsonMapper json) {
    this.json = json;
  }

  List<SourceRecord> records(JsonNode answer, ExtractionSettings settings) {
    JsonNode found = answer.at(settings.paging().recordsField());
    if (!found.isArray()) {
      throw new StepFailedException("The answer holds no list of records", null);
    }
    List<SourceRecord> records = new ArrayList<>(found.size());
    for (JsonNode node : found) {
      records.add(toRecord(node, settings));
    }
    return records;
  }

  private SourceRecord toRecord(JsonNode node, ExtractionSettings settings) {
    String field = settings.changes().field();
    JsonNode marker = field == null ? null : node.at(field);
    settings.personalData().removed().forEach(pointer -> each(node, pointer, RecordTree::remove));
    settings.personalData().masked().forEach(pointer -> each(node, pointer, RecordTree::mask));
    String text = json.writeValueAsString(node);
    return new SourceRecord(
        text,
        marker == null || marker.isMissingNode() || marker.isNull() ? null : marker.asString(),
        Digests.sha256(text.getBytes(StandardCharsets.UTF_8)).substring(0, 16));
  }

  private static List<String> steps(String pointer) {
    return Pattern.compile("/")
        .splitAsStream(pointer.substring(1))
        .map(step -> step.replace("~1", "/").replace("~0", "~"))
        .toList();
  }

  /** Calls the action with each node that can hold the field, and the last step to the field. */
  private static void each(JsonNode record, String pointer, BiConsumer<JsonNode, String> action) {
    List<String> steps = steps(pointer);
    List<JsonNode> holders = List.of(record);
    for (String step : steps.subList(0, steps.size() - 1)) {
      holders = holders.stream().flatMap(holder -> children(holder, step).stream()).toList();
    }
    holders.forEach(holder -> action.accept(holder, steps.getLast()));
  }

  private static void remove(JsonNode holder, String step) {
    if (holder instanceof ObjectNode object) {
      if (step.equals(EACH)) {
        object.removeAll();
      } else {
        object.remove(step);
      }
    } else if (holder instanceof ArrayNode array && step.equals(EACH)) {
      array.removeAll();
    }
  }

  private static void mask(JsonNode holder, String step) {
    if (holder instanceof ObjectNode object) {
      List<String> names = step.equals(EACH) ? List.copyOf(object.propertyNames()) : List.of(step);
      names.forEach(name -> masked(object.path(name)).ifPresent(text -> object.put(name, text)));
    } else if (holder instanceof ArrayNode array && step.equals(EACH)) {
      IntStream.range(0, array.size())
          .forEach(index -> masked(array.path(index)).ifPresent(text -> array.set(index, text)));
    }
  }

  private static Optional<String> masked(JsonNode value) {
    return value.isString() ? Optional.of(PersonalData.mask(value.asString())) : Optional.empty();
  }

  private static List<JsonNode> children(JsonNode node, String step) {
    if (step.equals(EACH)) {
      return List.copyOf(node.values());
    }
    JsonNode child = node.get(step);
    return child == null ? List.of() : List.of(child);
  }
}
