package com.kbi.etl.adapter.out.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

/** The distance between requests, on a clock that only sleeping moves. */
class RequestPacerTest {

  private final AtomicLong now = new AtomicLong(1_000);
  private final RequestPacer pacer =
      new RequestPacer(now::get, duration -> now.addAndGet(duration.toNanos()));

  private Duration elapsed(long since) {
    return Duration.ofNanos(now.get() - since);
  }

  @Test
  void keepsTheRate() throws Exception {
    for (int i = 0; i < 61; i++) {
      pacer.await(60);
    }
    assertThat(elapsed(1_000)).isEqualTo(Duration.ofSeconds(60));
  }

  @Test
  @DisplayName("AC-005: after Retry-After: 30 there is no request for 30 seconds")
  void letsNothingGoDuringPause() throws Exception {
    pacer.await(60_000);
    Duration pause =
        RetryAfter.of(429, headers(HttpHeaders.RETRY_AFTER, "30"), Instant.EPOCH).orElseThrow();
    pacer.pause(pause);
    pacer.pause(Duration.ofSeconds(1));
    pacer.await(60_000);
    assertThat(elapsed(1_000)).isEqualTo(Duration.ofSeconds(30));
  }

  private static HttpHeaders headers(String... pairs) {
    HttpHeaders headers = new HttpHeaders();
    for (int i = 0; i < pairs.length; i += 2) {
      headers.set(pairs[i], pairs[i + 1]);
    }
    return headers;
  }

  @Test
  void readsEveryWayToAskForPause() {
    Instant at = Instant.parse("2026-12-26T10:00:00Z");
    String soon = "Sat, 26 Dec 2026 10:00:20 GMT";
    assertThat(RetryAfter.of(503, headers("Retry-After", soon), at))
        .contains(Duration.ofSeconds(20));
    assertThat(RetryAfter.of(503, headers("Retry-After", soon), at.plusSeconds(60)))
        .contains(Duration.ZERO);
    assertThat(RetryAfter.of(429, headers("Retry-After", "soon"), at))
        .contains(Duration.ofSeconds(60));
    assertThat(RetryAfter.of(503, headers(), at)).isEmpty();
    assertThat(RetryAfter.of(500, headers("Retry-After", "1"), at)).isEmpty();
    String reset = Long.toString(at.getEpochSecond() + 9);
    assertThat(
            RetryAfter.of(
                403, headers("X-RateLimit-Remaining", "0", "X-RateLimit-Reset", reset), at))
        .contains(Duration.ofSeconds(10));
    assertThat(
            RetryAfter.of(
                403, headers("X-RateLimit-Remaining", "5", "X-RateLimit-Reset", reset), at))
        .isEmpty();
  }
}
