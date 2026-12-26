package com.kbi.etl.adapter.out.contract;

import com.kbi.etl.application.port.out.LakeDesign;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.DataCare;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.GoldTable;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.domain.model.QualityRule;
import com.kbi.etl.domain.model.QualityRule.Kind;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import org.springframework.core.io.Resource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the tables of the lake from the reviewed YAML files, one for each dataset. */
public final class YamlLakeDesign implements LakeDesign {

  private final List<LakeDataset> datasets;

  /** Reads all files once; one that is not valid stops the start. */
  public YamlLakeDesign(List<Resource> files, JsonMapper json) {
    this.datasets = files.stream().map(file -> read(file, json)).toList();
    Set<String> names = new HashSet<>();
    datasets.stream()
        .flatMap(dataset -> dataset.gold().stream())
        .filter(table -> !names.add(table.name()))
        .findFirst()
        .ifPresent(table -> {
          throw new IllegalArgumentException("Two tables have the name " + table.name());
        });
  }

  private static LakeDataset read(Resource file, JsonMapper json) {
    JsonNode dataset;
    try (InputStream in = file.getInputStream()) {
      dataset = json.valueToTree(new Yaml(new SafeConstructor(new LoaderOptions())).load(in));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    JsonNode latest = dataset.get("latest-by");
    Map<String, ColumnType> types = new HashMap<>();
    dataset
        .path("types")
        .properties()
        .forEach(type -> types.put(type.getKey(), new ColumnType(type.getValue().asString())));
    return new LakeDataset(
        new DatasetName(Objects.requireNonNull(file.getFilename()).replaceFirst("\\.yaml$", "")),
        dataset.required("owner").asString(),
        dataset.required("description").asString(),
        dataset.required("key").valueStream().map(JsonNode::asString).toList(),
        latest == null ? null : latest.asString(),
        types,
        dataset.path("retired").valueStream().map(JsonNode::asString).collect(Collectors.toSet()),
        dataset.path("gold").properties().stream()
            .map(table -> gold(table.getKey(), table.getValue()))
            .toList(),
        care(dataset));
  }

  private static DataCare care(JsonNode dataset) {
    JsonNode quality = dataset.required("quality");
    JsonNode retired = dataset.get("retired-on");
    return new DataCare(
        List.of(
            rule(
                quality,
                Kind.FRESH,
                rule -> Duration.parse("PT" + rule.required("within").asString()).toSeconds()),
            rule(quality, Kind.ROWS, rule -> rule.required("at-least").asLong()),
            rule(quality, Kind.UNIQUE, rule -> 0L),
            rule(quality, Kind.REQUIRED, rule -> 0L)),
        texts(dataset.path("persons")),
        retired == null ? null : LocalDate.parse(retired.asString()));
  }

  private static QualityRule rule(JsonNode rules, Kind kind, ToLongFunction<JsonNode> limit) {
    JsonNode rule = rules.required(kind.name().toLowerCase(Locale.ROOT));
    return new QualityRule(
        kind,
        QualityRule.Severity.valueOf(rule.required("severity").asString().toUpperCase(Locale.ROOT)),
        rule.path("columns").valueStream().map(JsonNode::asString).toList(),
        limit.applyAsLong(rule));
  }

  private static Map<String, String> texts(JsonNode node) {
    return node.properties().stream()
        .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().asString()));
  }

  private static GoldTable gold(String name, JsonNode table) {
    return new GoldTable(
        name,
        table.required("owner").asString(),
        table.required("description").asString(),
        table.required("columns").properties().stream()
            .map(column ->
                new LakeColumn(column.getKey(), new ColumnType(column.getValue().asString())))
            .toList(),
        table.path("warehouse").asBoolean(false),
        texts(table.path("persons")),
        table.required("sql").asString());
  }

  @Override
  public List<LakeDataset> datasets() {
    return datasets;
  }
}
