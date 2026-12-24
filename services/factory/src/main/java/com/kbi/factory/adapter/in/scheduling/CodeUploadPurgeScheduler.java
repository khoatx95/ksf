package com.kbi.factory.adapter.in.scheduling;

import com.kbi.factory.application.port.in.DiscardCodeUploadsUseCase;
import org.springframework.scheduling.annotation.Scheduled;

/** Discards the code uploads that stayed incomplete (PRD-008 NFR-002). */
public final class CodeUploadPurgeScheduler {

  private final DiscardCodeUploadsUseCase uploads;

  /** Discards through the use case. */
  public CodeUploadPurgeScheduler(DiscardCodeUploadsUseCase uploads) {
    this.uploads = uploads;
  }

  /** One pass over the stale uploads. */
  @Scheduled(fixedDelayString = "${factory.submissions.upload-purge-interval}")
  public void discard() {
    uploads.discardStaleUploads();
  }
}
