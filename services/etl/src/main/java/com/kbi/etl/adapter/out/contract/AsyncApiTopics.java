package com.kbi.etl.adapter.out.contract;

import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.port.out.TopicContract;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.core.io.Resource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Reads the topics and their schemas from the service's AsyncAPI contract. */
public final class AsyncApiTopics implements TopicContract {

  private static final String DIALECT = "https://json-schema.org/draft/2020-12/schema";

  private final JsonNode document;
  private final Map<String, EventTopic> topics = new TreeMap<>();

  /** Reads the document once; one that does not describe its topics stops the start. */
  public AsyncApiTopics(Resource contract, JsonMapper json) {
    try (InputStream in = contract.getInputStream()) {
      Object tree = new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
      this.document = json.valueToTree(tree);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    for (JsonNode channel : document.required("channels")) {
      EventTopic topic = topic(channel);
      topics.put(topic.name(), topic);
    }
  }

  private EventTopic topic(JsonNode channel) {
    JsonNode message = resolved(channel.required("messages").iterator().next());
    ObjectNode schema = ((ObjectNode) resolved(message.required("payload"))).deepCopy();
    schema.put("$schema", DIALECT);
    if (schema.toString().contains("\"$ref\"")) {
      throw new IllegalStateException("A payload schema refers to no other schema");
    }
    JsonNode kafka = channel.required("bindings").required("kafka");
    Map<String, String> settings = new HashMap<>();
    kafka
        .required("topicConfiguration")
        .properties()
        .forEach(setting -> settings.put(setting.getKey(), setting.getValue().asString()));
    return new EventTopic(
        channel.required("address").asString(),
        schema.toString(),
        kafka.required("partitions").asInt(),
        settings);
  }

  private JsonNode resolved(JsonNode node) {
    JsonNode reference = node.get("$ref");
    return reference == null ? node : document.requiredAt(reference.asString().substring(1));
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
