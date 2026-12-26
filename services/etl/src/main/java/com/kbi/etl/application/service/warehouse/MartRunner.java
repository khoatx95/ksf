package com.kbi.etl.application.service.warehouse;

import com.kbi.etl.application.model.result.MartResult;
import com.kbi.etl.application.model.result.StepContext;
import com.kbi.etl.application.model.result.StepResult;
import com.kbi.etl.application.port.out.LakeDesign;
import com.kbi.etl.application.port.out.LakeTables;
import com.kbi.etl.application.service.JobRunner;
import com.kbi.etl.application.service.ports.WarehousePorts;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.GoldTable;
import com.kbi.etl.domain.model.JobKind;
import java.time.Clock;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Brings the marts up to date (PRD-022 FR-002, FR-003) in two steps: load the gold tables that they
 * read, and build them.
 */
public final class MartRunner implements JobRunner {

  private static final String BUILD = "build";

  private final WarehousePorts ports;
  private final LakeTables lake;
  private final LakeDesign design;
  private final Clock clock;

  /** Reads gold tables from the lake. */
  public MartRunner(WarehousePorts ports, LakeTables lake, LakeDesign design, Clock clock) {
    this.ports = ports;
    this.lake = lake;
    this.design = design;
    this.clock = clock;
  }

  @Override
  public JobKind kind() {
    return JobKind.MARTS;
  }

  @Override
  public StepResult run(StepContext context) {
    if (context.checkpoint() == null) {
      design.datasets().stream()
          .flatMap(dataset -> dataset.gold().stream())
          .filter(GoldTable::isInWarehouse)
          .forEach(table -> ports.warehouse().load(table, lake.find(table.table()).orElse(null)));
      return StepResult.next(BUILD);
    }
    build();
    return StepResult.done(null);
  }

  private void build() {
    List<MartResult> results;
    try {
      results = ports.builder().build();
    } catch (StepFailedException e) {
      ports.metrics().built(false);
      throw e;
    }
    ports.marts().record(results, clock.instant());
    String refused =
        results.stream()
            .filter(result -> !result.failures().isEmpty())
            .map(result -> result.name() + " (" + String.join(", ", result.failures()) + ")")
            .collect(Collectors.joining("; "));
    ports.metrics().built(refused.isEmpty());
    if (!refused.isEmpty()) {
      throw new StepFailedException("These marts keep their last version: " + refused, null);
    }
  }
}
