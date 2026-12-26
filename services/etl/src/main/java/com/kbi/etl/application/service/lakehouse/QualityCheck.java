package com.kbi.etl.application.service.lakehouse;

import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.command.EngineJob.Query;
import com.kbi.etl.application.model.command.EngineJob.Table;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.RuleResult;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.domain.model.QualityRule;
import com.kbi.etl.domain.model.QualityRule.Kind;
import com.kbi.etl.domain.model.QualityRule.Severity;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Checks the rules of a dataset after each load (PRD-023 FR-001, FR-002). */
final class QualityCheck {

  private static final Logger LOG = LoggerFactory.getLogger(QualityCheck.class);
  private static final String SILVER = "silver";
  private static final String RESULT = "result";

  private final LakehousePorts ports;
  private final TransformRunner.Settings settings;

  QualityCheck(LakehousePorts ports, TransformRunner.Settings settings) {
    this.ports = ports;
    this.settings = settings;
  }

  /** The runs among the files that have a key more than once. */
  Set<UUID> repeating(LakeDataset dataset, TransformEngine engine, List<DataFile> files) {
    if (files.isEmpty()) {
      return Set.of();
    }
    StringBuilder keys = new StringBuilder();
    StringBuilder names = new StringBuilder();
    for (int i = 0; i < dataset.key().size(); i++) {
      keys.append(", ")
          .append(engine.field("payload", dataset.key().get(i)))
          .append(" as _key")
          .append(i);
      names.append(", _key").append(i);
    }
    String sql =
        """
        select distinct _run from (
          select _run%s from (select split_part(origin, '/', 2) as _run%s from bronze) r
          group by _run%s having count(*) > 1
        ) d
        """
            .formatted(names, keys, names);
    List<Table> tables =
        List.of(
            new Table(
                "bronze", ports.files().columns(), files.stream().map(DataFile::path).toList()));
    return ask(engine, tables, sql).stream()
        .map(row -> UUID.fromString(row.getFirst()))
        .collect(Collectors.toSet());
  }

  private static List<List<String>> ask(TransformEngine engine, List<Table> tables, String sql) {
    return Objects.requireNonNull(
        engine
            .run(EngineJob.question(tables, List.of(new Query(RESULT, sql))))
            .lists()
            .get(RESULT));
  }

  /** What a run did by a rule that looks at runs. */
  RuleResult ofRun(LakeDataset dataset, String rule, Severity severity, boolean isMet) {
    return new RuleResult(
        dataset.name(), rule, severity, isMet, isMet ? 0 : 1, 0, settings.clock().instant());
  }

  /** Whether a run with a key more than once is left out. */
  boolean refusesRepeating(LakeDataset dataset) {
    return settings.isBlocking()
        && dataset.care().rule(Kind.UNIQUE).severity() == Severity.BLOCKING;
  }

  /**
   * Checks the typed table and stores the results.
   *
   * @throws StepFailedException when a blocking rule is not met, which keeps the tables for readers
   *     as they are
   */
  void check(LakeDataset dataset, TransformEngine engine) {
    TableSnapshot silver = ports.tables().find(dataset.silver()).orElse(null);
    if (silver == null) {
      return;
    }
    Instant now = settings.clock().instant();
    List<Long> counts = counts(dataset, engine, silver);
    List<RuleResult> results =
        List.of(
            result(dataset, Kind.ROWS, counts.get(0), now),
            result(dataset, Kind.FRESH, counts.get(1), now),
            result(dataset, Kind.UNIQUE, counts.get(2), now),
            result(dataset, Kind.REQUIRED, counts.get(3), now));
    ports.quality().record(results);
    String broken =
        results.stream()
            .filter(result -> !result.isMetAt(now))
            .map(RuleResult::rule)
            .collect(Collectors.joining(", "));
    if (broken.isEmpty()) {
      return;
    }
    LOG.atWarn()
        .addKeyValue("dataset.name", dataset.name().value())
        .log("the dataset does not meet its rules: {}", broken);
    if (settings.isBlocking() && results.stream().anyMatch(result -> result.blocksAt(now))) {
      throw new StepFailedException(
          "The tables for readers stay as they are, because the data does not meet: " + broken,
          null);
    }
  }

  private static RuleResult result(LakeDataset dataset, Kind kind, long measured, Instant now) {
    QualityRule rule = dataset.care().rule(kind);
    // The age is judged when somebody asks.
    boolean isMet =
        kind == Kind.FRESH || (kind == Kind.ROWS ? measured >= rule.limit() : measured == 0);
    return new RuleResult(
        dataset.name(), RuleResult.name(kind), rule.severity(), isMet, measured, rule.limit(), now);
  }

  private static List<Long> counts(
      LakeDataset dataset, TransformEngine engine, TableSnapshot silver) {
    String keys = TypedSql.each(engine, dataset.key(), "%s", ", ");
    String sql =
        """
        select count(*), coalesce(max(%s), 0),
          (select count(*) from (select 1 as one from silver group by %s having count(*) > 1) d),
          coalesce(sum(case when %s then 1 else 0 end), 0)
        from silver
        """
            .formatted(
                engine.seconds("_received_at"),
                keys,
                TypedSql.each(
                    engine, dataset.care().rule(Kind.REQUIRED).columns(), "%s is null", " or "));
    List<Table> tables =
        List.of(
            new Table(
                SILVER, silver.columns(), silver.files().stream().map(DataFile::path).toList()));
    return ask(engine, tables, sql).getFirst().stream().map(Long::valueOf).toList();
  }
}
