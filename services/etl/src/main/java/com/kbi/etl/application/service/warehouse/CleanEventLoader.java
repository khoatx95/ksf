package com.kbi.etl.application.service.warehouse;

import com.kbi.etl.application.model.command.WarehouseEvent;
import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.application.port.in.LoadCleanEventsUseCase;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.service.ports.WarehousePorts;
import com.kbi.etl.domain.model.DatasetName;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Loads clean events and measures how long they took. */
public final class CleanEventLoader implements LoadCleanEventsUseCase {

  private final WarehousePorts ports;
  private final TopicContract contract;
  private final Clock clock;

  /** Loads the datasets of the contract. */
  public CleanEventLoader(WarehousePorts ports, TopicContract contract, Clock clock) {
    this.ports = ports;
    this.contract = contract;
    this.clock = clock;
  }

  @Override
  public Set<DatasetName> datasets() {
    return contract.datasets().stream().map(EventDataset::name).collect(Collectors.toSet());
  }

  @Override
  public void load(List<WarehouseEvent> events) {
    if (events.isEmpty()) {
      return;
    }
    ports.warehouse().store(events);
    Instant now = clock.instant();
    events.stream()
        .collect(Collectors.groupingBy(WarehouseEvent::dataset))
        .forEach((dataset, loaded) -> {
          Instant oldest =
              loaded.stream().map(WarehouseEvent::time).min(Comparator.naturalOrder()).orElse(now);
          ports.metrics().loaded(dataset, loaded.size(), Duration.between(oldest, now));
        });
  }
}
