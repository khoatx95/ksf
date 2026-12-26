package com.kbi.etl.application.service.warehouse;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.application.model.result.MartState;
import com.kbi.etl.support.MemoryWarehouse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WarehouseWatchTest {

  private final MemoryWarehouse warehouse = new MemoryWarehouse();

  @Test
  @DisplayName("FR-007: size, stopped queries and marts that are too old are shown")
  void showsState() {
    warehouse.bytes = 800;
    warehouse.longQueries = 2;
    Instant now = warehouse.clock.instant();
    warehouse.states =
        List.of(
            state("fresh", now.minus(Duration.ofHours(2))),
            state("old", now.minus(Duration.ofHours(3))),
            state("never", null));

    new WarehouseWatch(
            warehouse.ports(),
            new WarehouseWatch.Limits(1000, Duration.ofSeconds(60)),
            warehouse.clock)
        .check();

    assertThat(warehouse.meters.get("kbi.etl.warehouse.disk-used-ratio").gauge().value())
        .isEqualTo(0.8);
    assertThat(warehouse.meters.get("kbi.etl.warehouse.queries-stopped").counter().count())
        .isEqualTo(2);
    assertThat(warehouse.gauge("mart-overdue", "fresh")).isZero();
    assertThat(warehouse.gauge("mart-overdue", "old")).isEqualTo(1);
    assertThat(warehouse.gauge("mart-overdue", "never")).isEqualTo(1);
    assertThat(warehouse.gauge("mart-refused", "old")).isZero();
  }

  private static MartState state(String name, @Nullable Instant refreshedAt) {
    return new MartState(name, "@me", Duration.ofHours(3), refreshedAt, 1, List.of());
  }
}
