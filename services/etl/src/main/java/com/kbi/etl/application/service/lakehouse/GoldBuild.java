package com.kbi.etl.application.service.lakehouse;

import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.command.EngineJob.Table;
import com.kbi.etl.application.model.command.TableChange;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.EngineResult;
import com.kbi.etl.application.model.result.TableInput;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.GoldTable;
import com.kbi.etl.domain.model.LakeDataset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Makes the tables for readers anew when their input or their definition changed. */
final class GoldBuild {

  private static final String SILVER = "silver";

  private final LakehousePorts ports;

  GoldBuild(LakehousePorts ports) {
    this.ports = ports;
  }

  /** The table is made of all of its input, so it has the same origins (PRD-023 FR-005). */
  private static Map<String, Long> positions(TableSnapshot silver, @Nullable TableSnapshot before) {
    Map<String, Long> positions = new HashMap<>();
    positions.put(SILVER, silver.version());
    TableInput.of(silver.positions())
        .filter(input ->
            before == null
                || !Objects.equals(before.positions().get(input.position()), input.value()))
        .forEach(input -> positions.put(input.position(), input.value()));
    return positions;
  }

  /** Makes the tables of the dataset. */
  void build(LakeDataset dataset, TransformEngine engine) {
    ports
        .tables()
        .find(dataset.silver())
        .ifPresent(silver -> dataset.gold().forEach(table -> build(table, silver, engine)));
  }

  private void build(GoldTable table, TableSnapshot silver, TransformEngine engine) {
    TableSnapshot current = ports.tables().find(table.table()).orElse(null);
    Map<String, String> properties =
        Map.of(
            "owner", table.owner(), "description", table.description(), "definition", table.sql());
    if (current != null
        && Objects.equals(current.positions().get(SILVER), silver.version())
        && current.properties().equals(properties)
        && current.columns().equals(table.columns())) {
      return;
    }
    String columns =
        table.columns().stream()
            .map(column ->
                "cast(%s as %s) as %s"
                    .formatted(
                        engine.quoted(column.name()),
                        engine.type(column.type()),
                        engine.quoted(column.name())))
            .collect(Collectors.joining(", "));
    EngineResult result =
        engine.run(
            new EngineJob(
                List.of(
                    new Table(
                        SILVER,
                        silver.columns(),
                        silver.files().stream().map(DataFile::path).toList())),
                List.of(),
                List.of(),
                "select " + columns + " from (" + table.sql() + ") q",
                table.table().folder() + UUID.randomUUID()));
    TableChange change =
        new TableChange(
            "BUILD",
            table.columns(),
            properties,
            result.files(),
            current == null ? List.of() : current.files(),
            positions(silver, current));
    if (!ports.tables().commit(table.table(), current, change)) {
      throw new StepFailedException("Somebody else changed the table at the same time", null);
    }
  }
}
