package com.kbi.etl.adapter.in.scheduling;

import com.kbi.etl.application.port.in.WatchQualityUseCase;
import org.springframework.scheduling.annotation.Scheduled;

/** Looks at the state of the data every few seconds. */
public class QualityWatcher {

  private final WatchQualityUseCase quality;

  /** Looks with the use case. */
  public QualityWatcher(WatchQualityUseCase quality) {
    this.quality = quality;
  }

  /** An alert is sent within 5 minutes, of which this is a part (PRD-023 NFR-001). */
  @Scheduled(fixedDelayString = "${etl.data-quality.check-interval}")
  public void check() {
    quality.check();
  }
}
