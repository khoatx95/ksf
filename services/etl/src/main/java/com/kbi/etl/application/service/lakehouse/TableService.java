package com.kbi.etl.application.service.lakehouse;

import com.kbi.etl.application.model.command.TableChange;
import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.TableDetails;
import com.kbi.etl.application.model.result.TableInput;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.model.result.TableVersion;
import com.kbi.etl.application.port.in.ReadTablesUseCase;
import com.kbi.etl.application.port.in.RestoreTableUseCase;
import com.kbi.etl.application.service.AuditTrail;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.Layer;
import com.kbi.etl.domain.model.Role;
import com.kbi.etl.domain.model.TableName;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** Shows the tables for readers and brings back earlier versions (PRD-021 FR-008). */
public final class TableService implements ReadTablesUseCase, RestoreTableUseCase {

  private final LakehousePorts ports;
  private final AuditTrail audit;

  /** Reads the tables. */
  public TableService(LakehousePorts ports, AuditPorts audit) {
    this.ports = ports;
    this.audit = new AuditTrail(audit);
  }

  @Override
  public Page<TableDetails> list(Caller caller, Layer layer, PageQuery page) {
    caller.require(Role.READER);
    readable(layer);
    List<TableDetails> found =
        ports.tables().list(layer).stream()
            .filter(table -> page.after() == null || table.name().compareTo(page.after()) > 0)
            .limit(page.limit() + 1L)
            .flatMap(table -> ports.tables().find(table).stream())
            .map(TableService::details)
            .toList();
    return Page.of(found, page.limit(), table -> table.snapshot().table().name());
  }

  @Override
  public Page<TableVersion> versions(
      Caller caller, TableName table, int limit, @Nullable Long before) {
    caller.require(Role.READER);
    current(table);
    return Page.of(
        ports.tables().versions(table, limit + 1, before),
        limit,
        version -> Long.toString(version.version()));
  }

  @Override
  public Page<TableInput> inputs(Caller caller, TableName table, long version, PageQuery page) {
    caller.require(Role.READER);
    readable(table.layer());
    TableSnapshot found =
        ports
            .tables()
            .find(table, version)
            .orElseThrow(() -> new ResourceNotFoundException("Table version"));
    return Page.of(
        TableInput.of(found.positions())
            .filter(input -> page.after() == null || input.position().compareTo(page.after()) > 0)
            .sorted(Comparator.comparing(TableInput::position))
            .limit(page.limit() + 1L)
            .toList(),
        page.limit(),
        TableInput::position);
  }

  @Override
  public TableDetails restore(Caller caller, TableName table, long version) {
    caller.require(Role.OPERATOR);
    TableSnapshot current = current(table);
    TableSnapshot wanted =
        ports
            .tables()
            .find(table, version)
            .orElseThrow(() -> new ResourceNotFoundException("Table version"));
    Set<DataFile> now = Set.copyOf(current.files());
    Set<DataFile> then = Set.copyOf(wanted.files());
    List<DataFile> added = then.stream().filter(file -> !now.contains(file)).toList();
    if (!added.isEmpty()) {
      Set<String> stored = Set.copyOf(ports.lake().list(table.folder()));
      if (!added.stream().allMatch(file -> stored.contains(file.path()))) {
        throw new ResourceNotFoundException("Table version");
      }
    }
    boolean first =
        ports
            .tables()
            .commit(
                table,
                current,
                new TableChange(
                    "RESTORE",
                    wanted.columns(),
                    wanted.properties(),
                    added,
                    now.stream().filter(file -> !then.contains(file)).toList(),
                    Map.of()));
    if (!first) {
      throw new ConflictException("TABLE_CHANGED", "The table was changed at the same time");
    }
    audit.record(
        caller.subject(),
        AuditAction.TABLE_RESTORED,
        "table/" + table.layer().folder() + "/" + table.name() + "/" + version);
    return details(current(table));
  }

  private TableSnapshot current(TableName table) {
    readable(table.layer());
    return ports.tables().find(table).orElseThrow(() -> new ResourceNotFoundException("Table"));
  }

  /** Received records are no table for readers, and a restored one would load runs again. */
  private static void readable(Layer layer) {
    if (layer == Layer.BRONZE) {
      throw new ResourceNotFoundException("Table");
    }
  }

  private static TableDetails details(TableSnapshot table) {
    return new TableDetails(
        table, table.properties().get("owner"), table.properties().get("description"));
  }
}
