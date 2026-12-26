package com.kbi.etl.support;

import com.kbi.etl.adapter.out.metrics.MicrometerWarehouseMetrics;
import com.kbi.etl.application.model.command.WarehouseEvent;
import com.kbi.etl.application.model.result.MartResult;
import com.kbi.etl.application.model.result.MartState;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.MartStore;
import com.kbi.etl.application.port.out.Warehouse;
import com.kbi.etl.application.service.ports.WarehousePorts;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.GoldTable;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** A warehouse that remembers what it was asked. */
public final class MemoryWarehouse implements Warehouse, MartStore {

  public final MutableClock clock = new MutableClock();
  public final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  public final List<String> loaded = new ArrayList<>();
  public final List<MartResult> recorded = new ArrayList<>();

  /** What the next build says; null when it gives no answer. */
  public @Nullable List<MartResult> results = List.of();

  public List<MartState> states = List.of();
  public long bytes;

  /** The datasets that the last build left out. */
  public Set<DatasetName> held = Set.of();

  public int longQueries;

  /** The ports with this warehouse behind them. */
  public WarehousePorts ports() {
    return new WarehousePorts(this, this::build, this, new MicrometerWarehouseMetrics(meters));
  }

  private List<MartResult> build(Set<DatasetName> datasets) {
    held = datasets;
    if (results == null) {
      throw new StepFailedException("no answer", null);
    }
    return results;
  }

  /** How many builds had the outcome. */
  public double builds(String outcome) {
    return meters.get("kbi.etl.warehouse.dbt-runs").tag("outcome", outcome).counter().count();
  }

  /** The gauge of the mart. */
  public double gauge(String name, String mart) {
    return meters.get("kbi.etl.warehouse." + name).tag("mart.name", mart).gauge().value();
  }

  @Override
  public void store(List<WarehouseEvent> events) {
    throw new UnsupportedOperationException();
  }

  @Override
  public boolean load(GoldTable table, @Nullable TableSnapshot snapshot) {
    return loaded.add(table.name());
  }

  @Override
  public long size() {
    return bytes;
  }

  @Override
  public int stopLongQueries(Duration allowed) {
    return longQueries;
  }

  @Override
  public void record(List<MartResult> marts, Instant at) {
    recorded.addAll(marts);
  }

  @Override
  public List<MartState> list() {
    return states;
  }
}
