package com.kbi.factory.adapter.in.scheduling;

import com.kbi.factory.application.port.in.PurgeExpiredChallengesUseCase;
import org.springframework.scheduling.annotation.Scheduled;

/** Deletes passkey challenges that expired without being used (PRD-006). */
public class ChallengePurgeScheduler {

  private final PurgeExpiredChallengesUseCase purge;

  /** Runs the purge use case. */
  public ChallengePurgeScheduler(PurgeExpiredChallengesUseCase purge) {
    this.purge = purge;
  }

  /** One run, on the schedule of the other retention job. */
  @Scheduled(cron = "${factory.storage.purge-cron}", zone = "UTC")
  public void purgeExpiredChallenges() {
    purge.purgeChallenges();
  }
}
