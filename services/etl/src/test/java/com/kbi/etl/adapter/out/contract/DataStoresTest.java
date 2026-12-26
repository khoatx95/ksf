package com.kbi.etl.adapter.out.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

@DisplayName("PRD-023 AC-006: every store has a job that deletes from it")
class DataStoresTest {

  private static final Pattern VOLUME = Pattern.compile("^ {2}(etl-[a-z-]+):$", Pattern.MULTILINE);

  private static Map<String, Object> part(String name) throws IOException {
    try (InputStream in = new ClassPathResource("stores.yaml").getInputStream()) {
      Map<String, Map<String, Object>> document = new Yaml().load(in);
      return Objects.requireNonNull(document.get(name));
    }
  }

  @Test
  @DisplayName("Each volume of the deployment belongs to a store or says why it needs no job")
  void namesEveryVolume() throws IOException {
    Set<String> named = new HashSet<>(part("others").keySet());
    part("stores").values().stream()
        .map(store -> (String) ((Map<?, ?>) store).get("volumes"))
        .forEach(named::add);
    String compose = Files.readString(Path.of("../../deploy/local/compose.yaml"));
    Set<String> volumes =
        VOLUME
            .matcher(compose.substring(compose.lastIndexOf("\nvolumes:")))
            .results()
            .map(volume -> volume.group(1))
            .collect(Collectors.toSet());

    assertThat(volumes).isNotEmpty().isSubsetOf(named);
    assertThat(named).contains("kafka-data");
  }

  @Test
  @DisplayName("A store belongs to a feature, and only those that are on need their job")
  void declaresStoresOfFeatures() {
    ClassPathResource file = new ClassPathResource("stores.yaml");

    assertThat(YamlStores.declared(file, "lakehouse"::equals))
        .containsExactlyInAnyOrder("raw-files", "lake-tables", "event-topics");
    assertThat(YamlStores.declared(file, feature -> true))
        .contains("warehouse", "service-database");
  }
}
