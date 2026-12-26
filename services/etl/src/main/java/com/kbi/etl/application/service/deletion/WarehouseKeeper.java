package com.kbi.etl.application.service.deletion;

import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.model.result.MartState;
import com.kbi.etl.application.port.out.LakeDesign;
import com.kbi.etl.application.port.out.MartStore;
import com.kbi.etl.application.port.out.WarehouseCleaner;
import com.kbi.etl.application.service.deletion.StoreKeeper.Erased;
import com.kbi.etl.domain.model.LakeDataset;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** Deletes from the warehouse. Its marts are made anew from what is left. */
public final class WarehouseKeeper implements StoreKeeper {

  private final WarehouseCleaner cleaner;
  private final MartStore marts;
  private final LakeDesign design;
  private final Duration retention;

  /** Keeps received events for the retention (PRD-023 NFR-004). */
  public WarehouseKeeper(
      WarehouseCleaner cleaner, MartStore marts, LakeDesign design, Duration retention) {
    this.cleaner = cleaner;
    this.marts = marts;
    this.design = design;
    this.retention = retention;
  }

  @Override
  public String store() {
    return "warehouse";
  }

  @Override
  public long expire(Instant now, boolean isDeleting) {
    LocalDate day = LocalDate.ofInstant(now, ZoneOffset.UTC);
    return cleaner.expire(now.minus(retention), isDeleting)
        + design.datasets().stream()
            .filter(dataset -> dataset.care().isRetired(day))
            .mapToLong(dataset -> cleaner.remove(dataset.name(), isDeleting))
            .sum();
  }

  @Override
  public Erased erase(ErasureTask task, boolean isDeleting) {
    long records = 0;
    for (LakeDataset dataset : design.datasets()) {
      String column = dataset.care().persons().get(task.person().kind());
      if (column != null) {
        records += cleaner.erase(dataset.name(), column, task.person().identifier(), isDeleting);
      }
    }
    return new Erased(records, records == 0 && areMartsNew(task));
  }

  /** Whether every mart was published after the last search, which left nothing in its input. */
  private boolean areMartsNew(ErasureTask task) {
    return task.request()
        .result(store())
        .map(last ->
            marts.list().stream()
                .map(MartState::refreshedAt)
                .allMatch(at -> at == null || at.isAfter(last.checkedAt())))
        .orElse(false);
  }
}
