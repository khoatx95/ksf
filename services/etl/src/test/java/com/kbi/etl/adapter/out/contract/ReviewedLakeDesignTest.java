package com.kbi.etl.adapter.out.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.adapter.out.json.JsonSchemaColumns;
import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.result.EngineResult;
import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.domain.model.GoldTable;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.support.Lakehouse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

class ReviewedLakeDesignTest {

  @TempDir Path folder;

  @Test
  @DisplayName("PRD-021 FR-004: every dataset has a reviewed file whose tables can be made")
  void makesEveryTable() throws IOException {
    JsonMapper json = JsonMapper.builder().build();
    Lakehouse lakehouse = new Lakehouse(folder);
    AsyncApiTopics topics =
        new AsyncApiTopics(new ClassPathResource("contract/asyncapi.yaml"), json);
    JsonSchemaColumns columns = new JsonSchemaColumns(json);
    List<LakeDataset> datasets = lakehouse.ports.design().datasets();

    assertThat(datasets)
        .extracting(LakeDataset::name)
        .containsExactlyInAnyOrderElementsOf(
            topics.datasets().stream().map(EventDataset::name).toList());
    for (EventDataset events : topics.datasets()) {
      LakeDataset dataset =
          datasets.stream()
              .filter(candidate -> candidate.name().equals(events.name()))
              .findFirst()
              .orElseThrow();
      List<LakeColumn> silver =
          events.changeKey().isEmpty()
              ? columns.columns(events.schema())
              : columns.changedColumns(events.schema());
      assertThat(silver).extracting(LakeColumn::name).containsAll(dataset.key());
      for (GoldTable table : dataset.gold()) {
        EngineResult result =
            lakehouse.engine.run(
                new EngineJob(
                    List.of(new EngineJob.Table("silver", silver, List.of())),
                    List.of(new EngineJob.Query("made", table.sql())),
                    List.of(
                        new EngineJob.Query(
                            "columns", "select column_name from (describe select * from made)")),
                    "select 1 as nothing where false",
                    "nothing"));
        assertThat(Objects.requireNonNull(result.lists().get("columns")))
            .as(table.name())
            .containsExactlyElementsOf(
                table.columns().stream().map(column -> List.of(column.name())).toList());
      }
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{description: d, key: [id]}",
        "{owner: me, key: [id]}",
        "{owner: me, description: '', key: [id]}",
        "{owner: me, description: d, key: []}",
        "{owner: me, description: d, key: [id], gold: {t: {description: d, columns: {a: DATE}, sql:"
            + " s}}}",
        "{owner: me, description: d, key: [id], gold: {t: {owner: '', description: d, columns: {a:"
            + " DATE}, sql: s}}}",
        "{owner: me, description: d, key: [id], gold: {t: {owner: me, description: d, columns: {a:"
            + " INT}, sql: s}}}"
      })
  @DisplayName("PRD-021 FR-004: a file without owner, description, key or known types is refused")
  void refusesIncompleteFile(String content) {
    ByteArrayResource file =
        new ByteArrayResource(content.getBytes(StandardCharsets.UTF_8)) {
          @Override
          public String getFilename() {
            return "things.yaml";
          }
        };

    assertThatThrownBy(() -> new YamlLakeDesign(List.of(file), JsonMapper.builder().build()))
        .isInstanceOf(RuntimeException.class);
  }
}
