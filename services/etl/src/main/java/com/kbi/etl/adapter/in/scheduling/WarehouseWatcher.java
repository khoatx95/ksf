package com.kbi.etl.adapter.in.scheduling;

import com.kbi.etl.application.port.in.WatchWarehouseUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Checks the warehouse every few seconds. */
public class WarehouseWatcher {

  private static final Logger LOG = LoggerFactory.getLogger(WarehouseWatcher.class);

  private final WatchWarehouseUseCase warehouse;

  /** Checks with the use case. */
  public WarehouseWatcher(WatchWarehouseUseCase warehouse) {
    this.warehouse = warehouse;
  }

  /** A failure is one of this round only. */
  @Scheduled(fixedDelayString = "${etl.warehouse.check-interval}")
  public void check() {
    try {
      warehouse.check();
    } catch (RuntimeException e) {
      LOG.warn("The warehouse cannot be checked: {}", e.getMessage());
    }
  }
}
