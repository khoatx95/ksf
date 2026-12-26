package com.kbi.etl.adapter.out.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.domain.model.Capture;
import com.kbi.etl.domain.model.CapturedData;
import com.kbi.etl.domain.model.SourceType;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The files in captures/ against the contract of the topics. */
class ReviewedCapturesTest {

  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  @DisplayName("PRD-020 FR-004: the contract has exactly the columns that a reviewed file allows")
  void contractHasTheCapturedColumns() throws IOException {
    Resource[] files =
        new PathMatchingResourcePatternResolver().getResources("classpath:captures/*.yaml");
    AsyncApiTopics topics =
        new AsyncApiTopics(new ClassPathResource("contract/asyncapi.yaml"), json);
    List<Capture> captures = new YamlCaptures(List.of(files), json).all();

    assertThat(captures).hasSizeGreaterThanOrEqualTo(3);
    for (Capture capture : captures) {
      for (CapturedData data : capture.data()) {
        EventDataset dataset =
            topics.datasets().stream()
                .filter(candidate -> candidate.name().equals(data.dataset()))
                .findFirst()
                .orElseThrow();
        if (capture.type() == SourceType.POSTGRESQL || capture.type() == SourceType.MYSQL) {
          assertThat(columns(dataset)).containsExactlyInAnyOrderElementsOf(data.captured());
          assertThat(data.captured()).containsAll(dataset.changeKey());
          assertThat(data.masked()).doesNotContainAnyElementsOf(dataset.changeKey());
        } else {
          assertThat(dataset.changeKey()).isEmpty();
        }
      }
    }
  }

  private List<String> columns(EventDataset dataset) {
    JsonNode schema = json.readTree(dataset.schema());
    JsonNode row = schema.at("/properties/after");
    if (row.has("$ref")) {
      row = schema.at(row.get("$ref").asString().substring(1));
    }
    assertThat(row.get("additionalProperties").asBoolean(true)).isFalse();
    return List.copyOf(row.get("properties").propertyNames());
  }
}
