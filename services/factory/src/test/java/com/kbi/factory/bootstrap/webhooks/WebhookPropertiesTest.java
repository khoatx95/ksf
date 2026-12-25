package com.kbi.factory.bootstrap.webhooks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class WebhookPropertiesTest {

  private static final Duration INTERVAL = Duration.ofSeconds(30);
  private static final Duration STALE = Duration.ofMinutes(5);

  /** NFR-002: nothing that would find a missed result later than 15 minutes is accepted. */
  @Test
  void refusesLooksTooFarApart() {
    assertThatThrownBy(() -> new WebhookProperties(null, INTERVAL, Duration.ofMinutes(11), 50, 600))
        .hasMessageContaining("stale-after");
  }

  @Test
  void needsSecretThatCannotBeGuessed() {
    assertThatThrownBy(() -> new WebhookProperties(null, INTERVAL, STALE, 50, 600).requiredSecret())
        .hasMessageContaining("secret");
    assertThatThrownBy(
            () -> new WebhookProperties("short", INTERVAL, STALE, 50, 600).requiredSecret())
        .hasMessageContaining("secret");
    String long32 = "x".repeat(32);
    assertThat(new WebhookProperties(long32, INTERVAL, STALE, 50, 600).requiredSecret())
        .isEqualTo(long32);
  }
}
