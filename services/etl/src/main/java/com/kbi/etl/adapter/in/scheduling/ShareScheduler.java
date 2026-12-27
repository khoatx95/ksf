package com.kbi.etl.adapter.in.scheduling;

import com.kbi.etl.application.port.in.ApplySharesUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Applies the shares every minute, so that one ends on its day (PRD-026 NFR-002). */
public class ShareScheduler {

  private static final Logger LOG = LoggerFactory.getLogger(ShareScheduler.class);

  private final ApplySharesUseCase shares;

  /** Applies with the use case. */
  public ShareScheduler(ApplySharesUseCase shares) {
    this.shares = shares;
  }

  /** A failure is one of this round only. */
  @Scheduled(fixedDelayString = "${etl.sharing.apply-interval}")
  public void apply() {
    try {
      shares.apply();
    } catch (RuntimeException e) {
      LOG.error("The shares cannot be applied", e);
    }
  }
}
