package com.kbi.etl.adapter.in.scheduling;

import com.kbi.etl.application.port.in.DeleteDataUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Deletes what must not be kept, a little at a time. */
public class DeletionScheduler {

  private static final Logger LOG = LoggerFactory.getLogger(DeletionScheduler.class);

  private final DeleteDataUseCase deletion;

  /** Deletes with the use case. */
  public DeletionScheduler(DeleteDataUseCase deletion) {
    this.deletion = deletion;
  }

  /** Deletes expired data. */
  @Scheduled(fixedDelayString = "${etl.data-quality.expire-interval}")
  public void expire() {
    deletion.expire();
  }

  /** Goes on with requests; a failure is one of this round only. */
  @Scheduled(fixedDelayString = "${etl.data-quality.erase-interval}")
  public void erase() {
    try {
      deletion.erase();
    } catch (RuntimeException e) {
      LOG.error("The requests to erase a person cannot be worked on", e);
    }
  }
}
