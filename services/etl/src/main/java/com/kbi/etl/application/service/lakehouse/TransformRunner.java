package com.kbi.etl.application.service.lakehouse;

import com.kbi.etl.application.model.command.TableChange;
import com.kbi.etl.application.model.result.StepContext;
import com.kbi.etl.application.model.result.StepResult;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.application.service.JobRunner;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.application.service.ports.LoadPorts;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.LakeDataset;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Brings what a dataset received into its tables (PRD-021), in four steps: load finished runs,
 * merge, check the rules of the dataset, and make the tables for readers. The same job runs on any
 * engine (FR-006).
 */
public final class TransformRunner implements JobRunner {

  /** The option of the job that names its dataset. */
  public static final String DATASET = "dataset";

  private static final String MERGE = "merge";
  private static final String CHECK = "check";
  private static final String BUILD = "build";
  private static final Duration TIDY_INTERVAL = Duration.ofDays(1);

  private final LakehousePorts ports;
  private final LoadPorts inputs;
  private final TopicContract contract;
  private final Function<DatasetName, TransformEngine> engines;
  private final Settings settings;
  private final Map<DatasetName, Instant> tidied = new ConcurrentHashMap<>();
  private final RunLoader loader;
  private final SilverMerge silver;
  private final QualityCheck quality;
  private final GoldBuild gold;

  /**
   * What the configuration decides.
   *
   * @param maxAttempts how often the orchestrator tries a step
   * @param retention how long versions that were replaced stay (PRD-021 NFR-003)
   * @param isBlocking whether data that breaks a blocking rule is kept from readers (PRD-023)
   */
  public record Settings(int maxAttempts, Duration retention, boolean isBlocking, Clock clock) {}

  /** Transforms each dataset with the engine that is chosen for it. */
  public TransformRunner(
      LakehousePorts ports,
      LoadPorts inputs,
      TopicContract contract,
      Function<DatasetName, TransformEngine> engines,
      Settings settings) {
    this.ports = ports;
    this.inputs = inputs;
    this.contract = contract;
    this.engines = engines;
    this.settings = settings;
    this.quality = new QualityCheck(ports, settings);
    this.loader = new RunLoader(ports, inputs, quality);
    this.silver = new SilverMerge(ports);
    this.gold = new GoldBuild(ports);
  }

  @Override
  public JobKind kind() {
    return JobKind.TRANSFORM;
  }

  @Override
  public StepResult run(StepContext context) {
    String name = context.job().options().get(DATASET);
    LakeDataset dataset =
        ports.design().datasets().stream()
            .filter(known -> known.name().value().equals(name))
            .findFirst()
            .orElseThrow(() ->
                new StepFailedException("No reviewed file describes the dataset " + name, null));
    try {
      return run(context, dataset, engines.apply(dataset.name()));
    } catch (RuntimeException e) {
      if (context.run().progress().attempts() + 1 >= settings.maxAttempts()) {
        ports.metrics().failed(dataset.name());
      }
      throw e;
    }
  }

  private StepResult run(StepContext context, LakeDataset dataset, TransformEngine engine) {
    String step = context.checkpoint();
    if (step == null) {
      noteColumnsOfEvents(dataset);
      loader.load(dataset, engine);
      return StepResult.next(MERGE);
    }
    if (step.equals(MERGE)) {
      silver.merge(dataset, engine, context.run().range());
      return StepResult.next(CHECK);
    }
    if (step.equals(CHECK)) {
      quality.check(dataset, engine);
      return StepResult.next(BUILD);
    }
    gold.build(dataset, engine);
    tidyDaily(dataset);
    return StepResult.done(null);
  }

  /** The columns of the events come from the contract, those of a run from its source. */
  private void noteColumnsOfEvents(LakeDataset dataset) {
    contract.datasets().stream()
        .filter(events -> events.name().equals(dataset.name()))
        .findFirst()
        .ifPresent(events -> {
          List<LakeColumn> columns =
              events.changeKey().isEmpty()
                  ? inputs.recordSchemas().columns(events.schema())
                  : inputs.recordSchemas().changedColumns(events.schema());
          new BronzeTable(ports)
              .append(dataset.bronze(), current -> noted(dataset, columns, current.orElse(null)));
        });
  }

  private Optional<TableChange> noted(
      LakeDataset dataset, List<LakeColumn> columns, @Nullable TableSnapshot current) {
    Map<String, String> before = current == null ? Map.of() : current.properties();
    Map<String, String> after = InputColumns.accept(before, "topic", columns, dataset);
    return after.equals(before)
        ? Optional.empty()
        : Optional.of(
            new TableChange(
                "NOTE", ports.files().columns(), after, List.of(), List.of(), Map.of()));
  }

  /** Reading the log of a week takes a while, so once a day is enough. */
  private void tidyDaily(LakeDataset dataset) {
    Instant now = settings.clock().instant();
    Instant last = tidied.get(dataset.name());
    if (last != null && last.isAfter(now.minus(TIDY_INTERVAL))) {
      return;
    }
    Instant before = now.minus(settings.retention());
    ports.tables().tidy(dataset.bronze(), before);
    ports.tables().tidy(dataset.silver(), before);
    dataset.gold().forEach(table -> ports.tables().tidy(table.table(), before));
    tidied.put(dataset.name(), now);
  }
}
