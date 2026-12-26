package com.kbi.etl.application.service.warehouse;

import com.kbi.etl.application.port.in.WatchWarehouseUseCase;
import com.kbi.etl.application.service.ports.WarehousePorts;
import java.time.Clock;
import java.time.Duration;

/** Measures the warehouse and holds readers to their limit, also those that raise it themselves. */
public final class WarehouseWatch implements WatchWarehouseUseCase {

  private final WarehousePorts ports;
  private final Limits limits;
  private final Clock clock;

  /**
   * What the configuration allows.
   *
   * @param bytes how large the warehouse may become
   * @param query how long a query of a reader may take
   */
  public record Limits(long bytes, Duration query) {}

  /** Watches with the limits. */
  public WarehouseWatch(WarehousePorts ports, Limits limits, Clock clock) {
    this.ports = ports;
    this.limits = limits;
    this.clock = clock;
  }

  @Override
  public void check() {
    ports.metrics().stopped(ports.warehouse().stopLongQueries(limits.query()));
    ports.metrics().size((double) ports.warehouse().size() / limits.bytes());
    ports.metrics().marts(ports.marts().list(), clock.instant());
  }
}
