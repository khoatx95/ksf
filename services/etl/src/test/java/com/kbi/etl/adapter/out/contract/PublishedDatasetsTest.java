package com.kbi.etl.adapter.out.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.adapter.in.web.graphql.DatasetSchema;
import com.kbi.etl.application.model.result.PublishedColumn;
import com.kbi.etl.application.model.result.PublishedDataset;
import com.kbi.etl.application.port.in.ReadDatasetsUseCase;
import com.kbi.etl.domain.model.GoldTable;
import com.kbi.etl.domain.model.LakeColumn;
import graphql.schema.idl.SchemaPrinter;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What the data API publishes, against the marts, the lake and both contracts (PRD-024). */
class PublishedDatasetsTest {

  private static final Path CONTRACT = Path.of("api", "schema.graphqls");

  private final JsonMapper json = JsonMapper.builder().build();
  private final List<PublishedDataset> datasets =
      new YamlPublishedCatalog(new ClassPathResource("datasets.yaml"), json).datasets();

  private JsonNode yaml(Path file) throws IOException {
    return json.valueToTree(
        new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(file)));
  }

  private static List<String> names(List<PublishedColumn> columns) {
    return columns.stream().map(PublishedColumn::name).toList();
  }

  @Test
  @DisplayName("FR-006: each mart has the same columns, restrictions and key as in the warehouse")
  void matchesMarts() throws IOException {
    Map<String, JsonNode> marts =
        yaml(Path.of("dbt", "models", "marts", "marts.yml"))
            .get("models")
            .valueStream()
            .collect(Collectors.toMap(mart -> mart.get("name").asString(), mart -> mart));

    assertThat(datasets).filteredOn(dataset -> !dataset.isGold()).isNotEmpty();
    for (PublishedDataset dataset : datasets) {
      if (dataset.isGold()) {
        continue;
      }
      JsonNode mart = Objects.requireNonNull(marts.get(dataset.source()), dataset.source());
      assertThat(dataset.description()).isEqualTo(mart.get("description").asString());
      List<JsonNode> columns = mart.get("columns").valueStream().toList();
      assertThat(names(dataset.columns()))
          .isEqualTo(columns.stream().map(column -> column.get("name").asString()).toList());
      for (int i = 0; i < columns.size(); i++) {
        PublishedColumn column = dataset.columns().get(i);
        assertThat(column.description()).isEqualTo(columns.get(i).get("description").asString());
        assertThat(column.isRestricted())
            .as(column.name())
            .isEqualTo(
                "RESTRICTED".equals(columns.get(i).at("/config/meta/classification").asString("")));
      }
      // The order of pages, and that no page leaves out a row.
      assertThat(texts(mart.at("/config/indexes/0/columns"))).isEqualTo(names(dataset.key()));
      assertThat(unique(mart, columns)).isEqualTo(names(dataset.key()));
    }
  }

  private static List<String> texts(JsonNode list) {
    return list.valueStream().map(JsonNode::asString).toList();
  }

  /** The columns whose values are tested to be unique together. */
  private static List<String> unique(JsonNode mart, List<JsonNode> columns) {
    JsonNode together = mart.at("/data_tests/0/unique_together/arguments/columns");
    return together.isMissingNode()
        ? columns.stream()
            .filter(column -> texts(column.path("data_tests")).contains("unique"))
            .map(column -> column.get("name").asString())
            .toList()
        : texts(together);
  }

  @Test
  @DisplayName("FR-003: each gold table is one that the warehouse gets")
  void matchesGold() throws IOException {
    Map<String, GoldTable> tables =
        new YamlLakeDesign(
                List.of(
                    new PathMatchingResourcePatternResolver()
                        .getResources("classpath:lakehouse/*.yaml")),
                json)
            .datasets().stream()
                .flatMap(dataset -> dataset.gold().stream())
                .collect(Collectors.toMap(GoldTable::name, table -> table));

    assertThat(datasets)
        .filteredOn(PublishedDataset::isGold)
        .isNotEmpty()
        .allSatisfy(dataset -> {
          GoldTable table = Objects.requireNonNull(tables.get(dataset.source()));
          assertThat(table.isInWarehouse()).isTrue();
          assertThat(
                  dataset.columns().stream()
                      .map(column -> new LakeColumn(column.name(), column.type())))
              .containsExactlyElementsOf(table.columns());
        });
  }

  @Test
  @DisplayName("FR-008: the contract of GraphQL is the graph that a client with all scopes gets")
  void matchesGraphContract() throws IOException {
    ReadDatasetsUseCase nobody =
        (ReadDatasetsUseCase)
            Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {ReadDatasetsUseCase.class},
                (proxy, method, arguments) -> {
                  throw new UnsupportedOperationException();
                });
    String schema =
        new SchemaPrinter(
                SchemaPrinter.Options.defaultOptions()
                    .includeDirectiveDefinitions(false)
                    .includeScalarTypes(true))
            .print(new DatasetSchema(nobody).of(datasets));
    Files.writeString(Path.of("target", "schema.graphqls"), schema);

    assertThat(Files.readString(CONTRACT).lines().filter(line -> !line.startsWith("#")))
        .as("Copy target/schema.graphqls below the comment of " + CONTRACT)
        .containsExactlyElementsOf(schema.lines().toList());
  }

  @Test
  @DisplayName("FR-004: the contract of REST has the filters and fields of each dataset")
  void matchesRestContract() throws IOException {
    JsonNode contract = yaml(Path.of("api", "openapi.yaml"));

    assertThat(
            contract.get("paths").propertyNames().stream()
                .filter(path -> path.startsWith("/v1/datasets/")))
        .containsExactlyInAnyOrderElementsOf(
            datasets.stream()
                .map(dataset -> "/v1/datasets/" + dataset.name().value() + "/records")
                .toList());
    for (PublishedDataset dataset : datasets) {
      JsonNode operation =
          contract
              .get("paths")
              .get("/v1/datasets/" + dataset.name().value() + "/records")
              .get("get");
      List<String> filters =
          dataset.columns().stream()
              .filter(PublishedColumn::isFilter)
              .map(PublishedColumn::field)
              .toList();
      assertThat(operation.get("parameters").valueStream().map(it -> it.get("name").asString()))
          .containsExactlyInAnyOrderElementsOf(
              Stream.concat(filters.stream(), Stream.of("limit", "cursor")).toList());
      String type = operation.get("operationId").asString().substring("list".length());
      JsonNode record = contract.at("/components/schemas/" + type);
      assertThat(record.get("properties").propertyNames())
          .containsExactlyElementsOf(
              dataset.columns().stream().map(PublishedColumn::field).toList());
      assertThat(record.get("required").valueStream().map(JsonNode::asString))
          .containsExactlyElementsOf(
              dataset.columns().stream()
                  .filter(column -> !column.isRestricted())
                  .map(PublishedColumn::field)
                  .toList());
    }
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "key: [id]       | key: [name]      | The key of people is restricted",
        "key: [id]       | key: [other]     | people",
        "filters: [id]   | filters: [name]  | A filter tells the values of its column: name",
        "filters: [id]   | filters: [other] | people has no columns [other]",
        "'id: {type: S'  | 'Id: {type: S'   | Not a name of a published column: Id"
      })
  @DisplayName("FR-006: a catalog that would show what is restricted stops the start")
  void refusesCatalog(String present, String instead, String message) {
    String catalog =
        """
        datasets:
          people:
            mart: people
            description: People.
            key: [id]
            filters: [id]
            columns:
              id: {type: STRING, description: Number.}
              name: {type: STRING, description: Name., classification: RESTRICTED}
        """;
    assertThat(read(catalog)).hasSize(1);
    assertThat(catalog).contains(present);

    assertThatThrownBy(() -> read(catalog.replace(present, instead))).hasMessageContaining(message);
  }

  private List<PublishedDataset> read(String catalog) {
    return new YamlPublishedCatalog(
            new ByteArrayResource(catalog.getBytes(StandardCharsets.UTF_8)), json)
        .datasets();
  }
}
