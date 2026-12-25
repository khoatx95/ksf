package com.kbi.factory.bootstrap.webhooks;

import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How published runs are followed (PRD-013).
 *
 * @param secret the webhook secret of the GitHub App; a secret, given by the environment
 * @param checkInterval how often the factory looks for pull requests that are due
 * @param staleAfter how long after a look a pull request is looked at again without any word
 * @param batch the most pull requests one look takes
 * @param requestsPerMinute the most webhooks taken from one address in a minute
 */
@ConfigurationProperties("factory.webhooks")
record WebhookProperties(
    @Nullable String secret,
    Duration checkInterval,
    Duration staleAfter,
    int batch,
    int requestsPerMinute) {

  /** A missed result is found within 15 minutes (NFR-002); this leaves room for the look. */
  private static final Duration LONGEST_STALE = Duration.ofMinutes(10);

  private static final int SHORTEST_SECRET = 16;

  WebhookProperties {
    if (checkInterval.isNegative() || checkInterval.isZero()) {
      throw new IllegalStateException("factory.webhooks.check-interval must be positive");
    }
    if (staleAfter.isNegative() || staleAfter.compareTo(LONGEST_STALE) > 0) {
      throw new IllegalStateException("factory.webhooks.stale-after must be at most 10m");
    }
    if (batch < 1 || batch > 500 || requestsPerMinute < 1) {
      throw new IllegalStateException(
          "factory.webhooks.batch must be 1 to 500 and requests-per-minute positive");
    }
  }

  /** The secret, which must be long enough that it cannot be guessed. */
  String requiredSecret() {
    if (secret == null || secret.length() < SHORTEST_SECRET) {
      throw new IllegalStateException(
          "factory.features.webhooks needs factory.webhooks.secret of at least 16 characters");
    }
    return secret;
  }
}
