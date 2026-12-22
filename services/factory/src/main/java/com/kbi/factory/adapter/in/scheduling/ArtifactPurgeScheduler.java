package com.kbi.factory.adapter.in.scheduling;

import com.kbi.factory.application.model.result.PurgeResult;
import com.kbi.factory.application.port.in.PurgeExpiredArtifactsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Deletes expired artifact content on a schedule, within 24 hours of expiry (PRD-002 NFR-003). */
public class ArtifactPurgeScheduler {

  private static final Logger LOG = LoggerFactory.getLogger(ArtifactPurgeScheduler.class);

  private final PurgeExpiredArtifactsUseCase purge;

  /** Runs the purge use case. */
  public ArtifactPurgeScheduler(PurgeExpiredArtifactsUseCase purge) {
    this.purge = purge;
  }

  /** One run; what fails stays due and is taken again by the next run. */
  @Scheduled(cron = "${factory.storage.purge-cron}", zone = "UTC")
  public void purgeExpiredContent() {
    PurgeResult result = purge.purgeExpired();
    if (result.deleted() > 0) {
      LOG.atInfo()
          .addKeyValue("retention.deleted", result.deleted())
          .log("deleted expired artifact content");
    }
    result
        .failures()
        .forEach(failure ->
            LOG.atWarn()
                .addKeyValue("retention.failure", failure)
                .log("expired artifact content not deleted; the next run retries"));
  }
}
