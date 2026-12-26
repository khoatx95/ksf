package com.kbi.etl.adapter.out.contract;

import static java.util.Comparator.comparing;

import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Enrichment;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.core.io.Resource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Reads the topics and their schemas from the service's AsyncAPI contract. */
public final class AsyncApiTopics implements TopicContract {

  private static final String DIALECT = "https://json-schema.org/draft/2020-12/schema";

  private static final Pattern RAW = Pattern.compile("etl\\.raw-([a-z0-9-]+)\\.v1");

  private final JsonNode document;
  private final List<EventDataset> datasets;
  private final Map<String, EventTopic> topics = new TreeMap<>();

  /** Reads the document once; one that does not describe its topics stops the start. */
  public AsyncApiTopics(Resource contract, JsonMapper json) {
    LoaderOptions options = new LoaderOptions();
    // The channels share their settings by aliases; the usual limit of 50 is for unknown documents.
    options.setMaxAliasesForCollections(1000);
    try (InputStream in = contract.getInputStream()) {
      Object tree = new Yaml(new SafeConstructor(options)).load(in);
      this.document = json.valueToTree(tree);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    for (JsonNode channel : document.required("channels")) {
      EventTopic topic = topic(channel);
      topics.put(topic.name(), topic);
    }
    this.datasets = readDatasets();
  }

  private EventTopic topic(JsonNode channel) {
    JsonNode kafka = channel.required("bindings").required("kafka");
    Map<String, String> settings = new HashMap<>();
    kafka
        .required("topicConfiguration")
        .properties()
        .forEach(setting -> settings.put(setting.getKey(), text(setting.getValue())));
    return new EventTopic(
        channel.required("address").asString(),
        schema(channel).toString(),
        kafka.required("partitions").asInt(),
        settings);
  }

  /** Kafka writes a list with commas. */
  private static String text(JsonNode setting) {
    return setting.isArray()
        ? setting.valueStream().map(JsonNode::asString).collect(Collectors.joining(","))
        : setting.asString();
  }

  private ObjectNode schema(JsonNode channel) {
    JsonNode message = resolved(channel.required("messages").iterator().next());
    ObjectNode schema = (ObjectNode) inlined(message.required("payload"));
    schema.put("$schema", DIALECT);
    return schema;
  }

  private JsonNode resolved(JsonNode node) {
    JsonNode reference = node.get("$ref");
    return reference == null ? node : document.requiredAt(reference.asString().substring(1));
  }

  /** A copy without references, so that readers of the schema need no other document. */
  private JsonNode inlined(JsonNode node) {
    JsonNode copy = resolved(node).deepCopy();
    if (copy instanceof ObjectNode object) {
      object.properties().forEach(entry -> entry.setValue(inlined(entry.getValue())));
    } else if (copy instanceof ArrayNode array) {
      for (int i = 0; i < array.size(); i++) {
        array.set(i, inlined(array.get(i)));
      }
    }
    return copy;
  }

  private List<EventDataset> readDatasets() {
    Map<String, JsonNode> channels = new TreeMap<>();
    for (JsonNode channel : document.required("channels")) {
      channels.put(channel.required("address").asString(), channel);
    }
    Map<DatasetName, Enrichment> enrichments = new TreeMap<>(comparing(DatasetName::value));
    List<DatasetName> names = new ArrayList<>();
    for (String address : channels.keySet()) {
      Matcher raw = RAW.matcher(address);
      if (raw.matches()) {
        DatasetName name = new DatasetName(raw.group(1));
        names.add(name);
        JsonNode enrichment =
            Objects.requireNonNull(channels.get(EventTopic.clean(name))).path("x-enrichment");
        if (!enrichment.isMissingNode()) {
          enrichments.put(
              name,
              new Enrichment(
                  new DatasetName(enrichment.required("dataset").asString()),
                  enrichment.required("key").asString(),
                  enrichment.required("field").asString()));
        }
      }
    }
    Set<DatasetName> references =
        enrichments.values().stream().map(Enrichment::dataset).collect(Collectors.toSet());
    return names.stream()
        .map(name -> {
          JsonNode raw = Objects.requireNonNull(channels.get(EventTopic.raw(name)));
          ObjectNode schema = schema(raw);
          return new EventDataset(
              name,
              schema.toString(),
              times("", schema),
              enrichments.get(name),
              references.contains(name),
              raw.at("/x-change-log/key").valueStream().map(JsonNode::asString).toList());
        })
        .toList();
  }

  /** The times of an event, also inside of objects; a list of times is not supported. */
  private static List<String> times(String pointer, JsonNode schema) {
    List<String> times = new ArrayList<>();
    schema
        .path("properties")
        .properties()
        .forEach(property -> {
          String place = pointer + "/" + property.getKey();
          if ("date-time".equals(property.getValue().path("format").asString(""))) {
            times.add(place);
          }
          times.addAll(times(place, property.getValue()));
        });
    return times;
  }

  @Override
  public List<EventDataset> datasets() {
    return datasets;
  }

  @Override
  public List<EventTopic> topics() {
    return List.copyOf(topics.values());
  }

  @Override
  public boolean has(String topic) {
    return topics.containsKey(topic);
  }
}
