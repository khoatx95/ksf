package com.kbi.etl.application.service.warehouse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.application.model.result.MartResult;
import com.kbi.etl.application.model.result.RuleResult;
import com.kbi.etl.application.model.result.StepContext;
import com.kbi.etl.application.model.result.StepResult;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.QualityRule.Severity;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunProgress;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.RunTrigger;
import com.kbi.etl.support.Lakehouse;
import com.kbi.etl.support.MemoryQuality;
import com.kbi.etl.support.MemoryWarehouse;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MartRunnerTest {

  private static final MartResult GOOD =
      new MartResult("orders_by_day", "@me", Duration.ofHours(3), List.of(), 2, false);
  private static final MartResult BAD =
      new MartResult("customers", "@me", Duration.ofHours(3), List.of("unique_id"), 0, false);

  @TempDir Path folder;

  private final MemoryQuality quality = new MemoryQuality();
  private boolean isBlocking = true;
  private final MemoryWarehouse warehouse = new MemoryWarehouse();

  private MartRunner runner() throws IOException {
    Lakehouse lakehouse = new Lakehouse(folder);
    return new MartRunner(
        warehouse.ports(),
        lakehouse.ports.tables(),
        lakehouse.ports.design(),
        quality,
        new MartRunner.Settings(isBlocking, warehouse.clock));
  }

  private static StepContext step(@Nullable String checkpoint) {
    JobDefinition job =
        new JobDefinition(
            new JobName("build-marts"), 1, JobKind.MARTS, null, List.of(), Map.of(), true);
    Run run =
        new Run(
            UUID.randomUUID(),
            job.name(),
            1,
            RunTrigger.OPERATOR,
            null,
            RunState.RUNNING,
            new RunProgress(0, checkpoint, 0, null),
            null,
            Instant.EPOCH,
            Instant.EPOCH,
            null);
    return new StepContext(job, run, 1, null);
  }

  @Test
  @DisplayName("FR-002: only the gold tables that marts read are loaded, also while they are empty")
  void loadsGoldTables() throws IOException {
    StepResult result = runner().run(step(null));

    assertThat(warehouse.loaded).containsExactly("order-totals");
    assertThat(result).isEqualTo(StepResult.next("build"));
  }

  @Test
  @DisplayName("FR-003: the marts are built and what became of them is stored")
  void buildsMarts() throws IOException {
    warehouse.results = List.of(GOOD);

    assertThat(runner().run(step("build"))).isEqualTo(StepResult.done(null));

    assertThat(warehouse.recorded).containsExactly(GOOD);
    assertThat(warehouse.builds("complete")).isEqualTo(1);
  }

  @Test
  @DisplayName("FR-004: a mart that was not replaced fails the run, after the others are stored")
  void tellsRefusedMart() {
    warehouse.results = List.of(GOOD, BAD);

    assertThatThrownBy(() -> runner().run(step("build")))
        .isInstanceOf(StepFailedException.class)
        .hasMessageContaining("customers (unique_id)")
        .hasMessageNotContaining("orders_by_day");

    assertThat(warehouse.recorded).containsExactly(GOOD, BAD);
    assertThat(warehouse.builds("failed")).isEqualTo(1);
  }

  @Test
  @DisplayName("PRD-023 FR-002: a dataset that breaks a blocking rule is held back from the marts")
  void holdsDataBack() throws IOException {
    DatasetName orders = new DatasetName("orders");
    quality.record(
        List.of(
            new RuleResult(orders, "rows", Severity.BLOCKING, false, 0, 1, Instant.EPOCH),
            new RuleResult(
                new DatasetName("devices"), "rows", Severity.WARNING, false, 0, 1, Instant.EPOCH),
            // The run is not loaded, so the data of the dataset is still good.
            new RuleResult(
                new DatasetName("customers"),
                RuleResult.UNIQUE_IN_RUN,
                Severity.BLOCKING,
                false,
                1,
                0,
                Instant.EPOCH)));
    warehouse.results =
        List.of(new MartResult("sales", "@me", Duration.ofHours(3), List.of("held"), 0, true));

    assertThat(runner().run(step("build"))).isEqualTo(StepResult.done(null));
    assertThat(warehouse.held).containsExactly(orders);

    isBlocking = false;
    runner().run(step("build"));
    assertThat(warehouse.held).isEmpty();
  }

  @Test
  @DisplayName("FR-004: a build that ends without an answer changes nothing")
  void survivesFailedBuild() {
    warehouse.results = null;

    assertThatThrownBy(() -> runner().run(step("build"))).isInstanceOf(StepFailedException.class);

    assertThat(warehouse.recorded).isEmpty();
    assertThat(warehouse.builds("failed")).isEqualTo(1);
  }
}
