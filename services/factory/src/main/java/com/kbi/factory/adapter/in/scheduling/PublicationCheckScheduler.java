package com.kbi.factory.adapter.in.scheduling;

import com.kbi.factory.application.port.in.CheckPublicationsUseCase;
import org.springframework.scheduling.annotation.Scheduled;

/** Looks at the open pull requests on a schedule (PRD-013). */
public class PublicationCheckScheduler {

  private final CheckPublicationsUseCase publications;

  /** Runs the use case. */
  public PublicationCheckScheduler(CheckPublicationsUseCase publications) {
    this.publications = publications;
  }

  /** One look at those that are due. */
  @Scheduled(
      fixedDelayString = "${factory.webhooks.check-interval}",
      initialDelayString = "${factory.webhooks.check-interval}")
  public void check() {
    publications.checkDue();
  }
}
