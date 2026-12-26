package com.kbi.etl.application.service.lakehouse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.ExtractionManifest;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.RuleResult;
import com.kbi.etl.application.model.result.TableInput;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.DataCare;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.GoldTable;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.domain.model.Layer;
import com.kbi.etl.domain.model.QualityRule;
import com.kbi.etl.domain.model.QualityRule.Kind;
import com.kbi.etl.domain.model.QualityRule.Severity;
import com.kbi.etl.domain.model.TableName;
import com.kbi.etl.support.DataCares;
import com.kbi.etl.support.Lakehouse;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("PRD-023: the rules of a dataset")
class QualityCheckTest {

  private static final String SCHEMA =
      """
      {"type":"object","properties":{"id":{"type":"string"},"city":{"type":"string"}}}
      """;
  private static final TableName GOLD = new TableName(Layer.GOLD, "people-by-city");
  private static final String CITIES = "select city, people from t order by city";

  @TempDir Path folder;

  private static LakeDataset people(List<QualityRule> rules) {
    return new LakeDataset(
        new DatasetName("people"),
        "owner",
        "People of the test.",
        List.of("id"),
        null,
        Map.of(),
        Set.of(),
        List.of(
            new GoldTable(
                "people-by-city",
                "owner",
                "How many live where.",
                List.of(
                    new LakeColumn("city", ColumnType.STRING),
                    new LakeColumn("people", ColumnType.BIGINT)),
                false,
                Map.of(),
                "select city, count(*) as people from silver group by city")),
        new DataCare(rules, Map.of(), null));
  }

  private static String person(String id, String city) {
    return "{\"id\":\"" + id + "\",\"city\":\"" + city + "\"}";
  }

  private static ExtractionManifest load(Lakehouse lakehouse, String... records) {
    lakehouse.schema("crm", "people", 1, SCHEMA);
    ExtractionManifest run = lakehouse.extracted("crm", "people", 1, records);
    lakehouse.complete(run);
    return run;
  }

  @Test
  @DisplayName("AC-001: a load with a duplicate key is not published, and the gold table stays")
  void refusesDuplicateKeys() throws IOException {
    Lakehouse lakehouse = Lakehouse.blocking(folder, people(DataCares.rules("city")));
    load(lakehouse, person("1", "Bonn"), person("2", "Bonn"));
    lakehouse.transform("people");
    final long published = lakehouse.tables.find(GOLD).orElseThrow().version();

    load(lakehouse, person("3", "Rome"), person("3", "Oslo"));
    lakehouse.transform("people");

    assertThat(lakehouse.rows(GOLD, CITIES)).containsExactly(List.of("Bonn", "2"));
    assertThat(lakehouse.tables.find(GOLD).orElseThrow().version()).isEqualTo(published);
    assertThat(lakehouse.quality.of("people", RuleResult.UNIQUE_IN_RUN).isMet()).isFalse();
    assertThat(lakehouse.counted("batches-refused", "people")).isEqualTo(1);
    assertThat(lakehouse.lake.list("bronze/people/source=crm/")).hasSize(1);

    // Nothing new comes, so nothing is different, and a good run ends it.
    lakehouse.transform("people");
    assertThat(lakehouse.quality.of("people", RuleResult.UNIQUE_IN_RUN).isMet()).isFalse();
    assertThat(lakehouse.counted("batches-refused", "people")).isEqualTo(1);
    load(lakehouse, person("3", "Rome"));
    lakehouse.transform("people");
    assertThat(lakehouse.quality.of("people", RuleResult.UNIQUE_IN_RUN).isMet()).isTrue();
    assertThat(lakehouse.rows(GOLD, CITIES))
        .containsExactly(List.of("Bonn", "2"), List.of("Rome", "1"));
  }

  @Test
  @DisplayName("FR-002: without the flag the same load is published and only reported")
  void onlyReportsWithoutFlag() throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder, people(DataCares.rules("city")));
    load(lakehouse, person("3", "Rome"), person("3", "Oslo"), "{\"id\":\"4\"}");

    lakehouse.transform("people");

    assertThat(lakehouse.tables.find(GOLD).orElseThrow().records()).isEqualTo(2);
    assertThat(lakehouse.quality.of("people", RuleResult.UNIQUE_IN_RUN).isMet()).isFalse();
    assertThat(lakehouse.quality.of("people", "required").measured()).isEqualTo(1);
  }

  @Test
  @DisplayName("FR-002: a missing value blocks the tables for readers until it is corrected")
  void blocksMissingValues() throws IOException {
    Lakehouse lakehouse = Lakehouse.blocking(folder, people(DataCares.rules("city")));
    load(lakehouse, person("1", "Bonn"));
    lakehouse.transform("people");

    load(lakehouse, "{\"id\":\"2\"}", person("3", "Bonn"));
    assertThatThrownBy(() -> lakehouse.transform("people"))
        .isInstanceOf(StepFailedException.class)
        .hasMessageContaining("required");
    assertThat(lakehouse.rows(GOLD, CITIES)).containsExactly(List.of("Bonn", "1"));
    Instant now = lakehouse.clock.instant();
    assertThat(lakehouse.quality.of("people", "required").blocksAt(now)).isTrue();

    lakehouse.clock.advance(Duration.ofMinutes(1));
    load(lakehouse, person("2", "Rome"));
    lakehouse.transform("people");
    assertThat(lakehouse.rows(GOLD, CITIES))
        .containsExactly(List.of("Bonn", "2"), List.of("Rome", "1"));
  }

  @Test
  @DisplayName("FR-001: too few rows and a duplicate in the table are found, with any severity")
  void countsRows() throws IOException {
    List<QualityRule> rules =
        List.of(
            new QualityRule(Kind.FRESH, Severity.BLOCKING, List.of(), 3600),
            new QualityRule(Kind.ROWS, Severity.WARNING, List.of(), 2),
            new QualityRule(Kind.UNIQUE, Severity.WARNING, List.of(), 0),
            new QualityRule(Kind.REQUIRED, Severity.WARNING, List.of("id"), 0));
    Lakehouse lakehouse = Lakehouse.blocking(folder, people(rules));
    load(lakehouse, person("1", "Bonn"), person("1", "Rome"));

    lakehouse.transform("people");

    assertThat(lakehouse.tables.find(GOLD)).isPresent();
    RuleResult rows = lakehouse.quality.of("people", "rows");
    assertThat(rows.isMet()).isFalse();
    assertThat(rows.measured()).isEqualTo(1);
    assertThat(rows.limit()).isEqualTo(2);

    lakehouse.clock.advance(Duration.ofHours(2));
    assertThat(lakehouse.quality.of("people", "fresh").blocksAt(lakehouse.clock.instant()))
        .isTrue();
    assertThatThrownBy(() -> lakehouse.transform("people")).hasMessageContaining("fresh");
  }

  @Test
  @DisplayName("AC-003: a gold table names the run and the version of the source behind it")
  void tellsOrigin() throws IOException {
    Lakehouse lakehouse = Lakehouse.blocking(folder, people(DataCares.rules("city")));
    final ExtractionManifest first = load(lakehouse, person("1", "Bonn"));
    lakehouse.transform("people");
    long before = lakehouse.tables.find(GOLD).orElseThrow().version();
    final ExtractionManifest second = load(lakehouse, person("2", "Rome"));
    load(lakehouse, person("3", "Rome"), person("3", "Rome"));
    lakehouse.transform("people");

    TableService service = new TableService(lakehouse.ports, Lakehouse.audit());
    PageQuery all = new PageQuery(100, null);
    assertThat(service.inputs(Lakehouse.operator(), GOLD, before, all).items())
        .containsExactly(new TableInput("run/crm/" + first.runId(), 1));
    assertThat(service.inputs(Lakehouse.operator(), GOLD, before + 1, all).items())
        .extracting(TableInput::part)
        .containsExactlyInAnyOrder(first.runId().toString(), second.runId().toString());
    Page<TableInput> page =
        service.inputs(Lakehouse.operator(), GOLD, before + 1, new PageQuery(1, null));
    assertThat(
            service
                .inputs(Lakehouse.operator(), GOLD, before + 1, new PageQuery(1, page.next()))
                .items())
        .hasSize(1)
        .doesNotContainAnyElementsOf(page.items());
    assertThatThrownBy(() -> service.inputs(Lakehouse.operator(), GOLD, 99, all))
        .isInstanceOf(ResourceNotFoundException.class);
  }
}
