package com.kbi.etl.adapter.out.contract;

import com.kbi.etl.application.port.out.Captures;
import com.kbi.etl.domain.model.Capture;
import com.kbi.etl.domain.model.CapturedData;
import com.kbi.etl.domain.model.Classification;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceType;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.core.io.Resource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the captures from the YAML files of the service, each named after its source. */
public final class YamlCaptures implements Captures {

  private final List<Capture> captures;

  /** Reads all files once; one that is not valid stops the start. */
  public YamlCaptures(List<Resource> files, JsonMapper json) {
    this.captures = files.stream().map(file -> read(file, json)).toList();
  }

  private static Capture read(Resource file, JsonMapper json) {
    String name = Objects.requireNonNull(file.getFilename()).replaceFirst("\\.yaml$", "");
    JsonNode capture;
    try (InputStream in = file.getInputStream()) {
      capture = json.valueToTree(new Yaml(new SafeConstructor(new LoaderOptions())).load(in));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return new Capture(
        new SourceName(name),
        SourceType.valueOf(capture.required("type").asString()),
        capture.required("data").properties().stream()
            .map(item -> data(item.getKey(), item.getValue()))
            .toList());
  }

  private static CapturedData data(String name, JsonNode item) {
    Map<String, Classification> columns = new HashMap<>();
    item.path("columns")
        .properties()
        .forEach(column ->
            columns.put(column.getKey(), Classification.valueOf(column.getValue().asString())));
    return new CapturedData(
        name,
        new DatasetName(item.required("dataset").asString()),
        columns,
        item.path("masked").valueStream().map(JsonNode::asString).collect(Collectors.toSet()));
  }

  @Override
  public List<Capture> all() {
    return captures;
  }
}
