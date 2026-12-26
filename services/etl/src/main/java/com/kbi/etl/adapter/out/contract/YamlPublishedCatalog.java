package com.kbi.etl.adapter.out.contract;

import com.kbi.etl.application.model.result.PublishedColumn;
import com.kbi.etl.application.model.result.PublishedDataset;
import com.kbi.etl.application.port.out.PublishedCatalog;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.DatasetName;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.io.Resource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads {@code datasets.yaml}, the reviewed list of what the data API publishes. */
public final class YamlPublishedCatalog implements PublishedCatalog {

  private final List<PublishedDataset> datasets;

  /** Reads the file once; one that is not valid stops the start. */
  public YamlPublishedCatalog(Resource file, JsonMapper json) {
    try (InputStream in = file.getInputStream()) {
      JsonNode document =
          json.valueToTree(new Yaml(new SafeConstructor(new LoaderOptions())).load(in));
      this.datasets =
          document.required("datasets").properties().stream()
              .map(dataset -> dataset(dataset.getKey(), dataset.getValue()))
              .sorted(Comparator.comparing(dataset -> dataset.name().value()))
              .toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Override
  public List<PublishedDataset> datasets() {
    return datasets;
  }

  private static PublishedDataset dataset(String name, JsonNode dataset) {
    Set<String> filters =
        dataset
            .required("filters")
            .valueStream()
            .map(JsonNode::asString)
            .collect(Collectors.toSet());
    Map<String, PublishedColumn> columns = new LinkedHashMap<>();
    dataset
        .required("columns")
        .properties()
        .forEach(column ->
            columns.put(
                column.getKey(),
                column(column.getKey(), column.getValue(), filters.remove(column.getKey()))));
    if (!filters.isEmpty()) {
      throw new IllegalArgumentException(name + " has no columns " + filters);
    }
    boolean isGold = dataset.has("gold");
    return new PublishedDataset(
        new DatasetName(name),
        dataset.required("description").asString(),
        isGold,
        dataset.required(isGold ? "gold" : "mart").asString(),
        List.copyOf(columns.values()),
        dataset
            .required("key")
            .valueStream()
            .map(column -> Objects.requireNonNull(columns.get(column.asString()), name))
            .toList());
  }

  private static PublishedColumn column(String name, JsonNode column, boolean isFilter) {
    return new PublishedColumn(
        name,
        new ColumnType(column.required("type").asString()),
        column.required("description").asString(),
        "RESTRICTED".equals(column.path("classification").asString("")),
        isFilter);
  }
}
