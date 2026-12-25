package com.kbi.factory.application.service;

import com.kbi.factory.application.port.in.ReceiveWebhookUseCase;
import com.kbi.factory.application.port.out.PublicationWatch;
import com.kbi.factory.application.port.out.WebhookAuthenticator;
import com.kbi.factory.application.port.out.WebhookMetrics;
import com.kbi.factory.domain.model.RepositoryName;
import java.time.Clock;
import org.jspecify.annotations.Nullable;

/** Takes word from the Git host: the named repository is looked at again soon (PRD-013). */
public final class WebhookService implements ReceiveWebhookUseCase {

  private final WebhookAuthenticator authenticator;
  private final PublicationWatch watch;
  private final WebhookMetrics metrics;
  private final Clock clock;

  /** Marks through the watch and counts. */
  public WebhookService(
      WebhookAuthenticator authenticator,
      PublicationWatch watch,
      WebhookMetrics metrics,
      Clock clock) {
    this.authenticator = authenticator;
    this.watch = watch;
    this.metrics = metrics;
    this.clock = clock;
  }

  @Override
  public boolean accepts(byte[] body, @Nullable String signature) {
    boolean signed = authenticator.signs(body, signature);
    if (!signed) {
      metrics.rejected();
    }
    return signed;
  }

  @Override
  public void received(@Nullable RepositoryName repository) {
    metrics.received();
    if (repository != null) {
      watch.markDue(repository, clock.instant());
    }
  }
}
