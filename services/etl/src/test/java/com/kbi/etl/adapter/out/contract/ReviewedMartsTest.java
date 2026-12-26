package com.kbi.etl.adapter.out.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** The review of the dbt project that CI makes (PRD-022 FR-005). */
class ReviewedMartsTest {

  private static final Path MARTS = Path.of("dbt", "models", "marts");

  private static final String COMPLETE =
      """
      models:
        - name: orders
          description: All orders.
          config: {meta: {owner: "@me", refreshed_within_hours: 3}}
          columns:
            - {name: order_id, description: Its number., data_tests: [not_null, unique]}
            - {name: city, description: Where it goes.}
      """;

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> list(Map<String, Object> node, String name) {
    return (List<Map<String, Object>>) node.getOrDefault(name, List.of());
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> map(Map<String, Object> node, String name) {
    return (Map<String, Object>) node.getOrDefault(name, Map.of());
  }

  private static boolean isBlank(@Nullable Object text) {
    return text == null || text.toString().isBlank();
  }

  /** What is missing, by mart. */
  private static List<String> faults(String yaml) {
    Map<String, Object> file = new Yaml(new SafeConstructor(new LoaderOptions())).load(yaml);
    List<String> faults = new ArrayList<>();
    for (Map<String, Object> mart : list(file, "models")) {
      Map<String, Object> meta = map(map(mart, "config"), "meta");
      if (isBlank(mart.get("description"))) {
        faults.add(mart.get("name") + ": description");
      }
      if (isBlank(meta.get("owner"))) {
        faults.add(mart.get("name") + ": owner");
      }
      if (!(meta.get("refreshed_within_hours") instanceof Integer hours) || hours < 1) {
        faults.add(mart.get("name") + ": refreshed_within_hours");
      }
      List<Map<String, Object>> columns = list(mart, "columns");
      if (columns.isEmpty()) {
        faults.add(mart.get("name") + ": columns");
      }
      columns.stream()
          .filter(column -> isBlank(column.get("description")))
          .forEach(column -> faults.add(mart.get("name") + ": " + column.get("name")));
      boolean isUnique =
          mart.getOrDefault("data_tests", "").toString().contains("unique_together")
              || columns.stream()
                  .map(column -> column.getOrDefault("data_tests", List.of()))
                  .anyMatch(tests -> tests instanceof List<?> names && names.contains("unique"));
      if (!isUnique) {
        faults.add(mart.get("name") + ": uniqueness test");
      }
    }
    return faults;
  }

  @Test
  @DisplayName("AC-004: every mart has an owner, a limit for its age, descriptions and a test")
  void describesEveryMart() throws IOException {
    String yaml = Files.readString(MARTS.resolve("marts.yml"));

    assertThat(faults(yaml)).isEmpty();
    Map<String, Object> file = new Yaml(new SafeConstructor(new LoaderOptions())).load(yaml);
    try (Stream<Path> files = Files.list(MARTS)) {
      assertThat(
              files
                  .map(path -> path.getFileName().toString())
                  .filter(name -> name.endsWith(".sql"))
                  .map(name -> name.substring(0, name.length() - ".sql".length())))
          .containsExactlyInAnyOrderElementsOf(
              list(file, "models").stream().map(mart -> String.valueOf(mart.get("name"))).toList());
    }
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "All orders.                | ''    | orders: description",
        "@me                        | ''    | orders: owner",
        ", refreshed_within_hours: 3 | ''   | orders: refreshed_within_hours",
        "hours: 3                   | hours: 0 | orders: refreshed_within_hours",
        "Where it goes.             | ''    | orders: city",
        "', unique'                 | ''    | orders: uniqueness test"
      })
  @DisplayName("AC-004: the check fails for a mart without one of them")
  void refusesIncompleteMart(String present, String instead, String fault) {
    assertThat(faults(COMPLETE)).isEmpty();
    assertThat(COMPLETE).contains(present);

    assertThat(faults(COMPLETE.replace(present, instead))).containsExactly(fault);
  }
}
