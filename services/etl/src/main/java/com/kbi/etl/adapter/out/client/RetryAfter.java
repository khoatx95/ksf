package com.kbi.etl.adapter.out.client;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/** Reads how long a source asks to wait. */
final class RetryAfter {

  private RetryAfter() {}

  /** The wait that a refusal names; empty when the answer is no request to slow down. */
  static Optional<Duration> of(int status, HttpHeaders headers, Instant now) {
    boolean tooMany = status == HttpStatus.TOO_MANY_REQUESTS.value();
    if (!tooMany && status != HttpStatus.FORBIDDEN.value() && status != UNAVAILABLE) {
      return Optional.empty();
    }
    Optional<Duration> named =
        Optional.ofNullable(headers.getFirst(HttpHeaders.RETRY_AFTER))
            .flatMap(value -> delay(value, now))
            .or(() -> untilReset(headers, now));
    return named.isEmpty() && tooMany ? Optional.of(DEFAULT) : named;
  }

  private static final int UNAVAILABLE = HttpStatus.SERVICE_UNAVAILABLE.value();
  private static final Duration DEFAULT = Duration.ofSeconds(60);
  private static final Pattern SECONDS = Pattern.compile("[0-9]{1,10}");

  private static Optional<Duration> delay(String value, Instant now) {
    if (SECONDS.matcher(value).matches()) {
      return Optional.of(Duration.ofSeconds(Long.parseLong(value)));
    }
    try {
      Instant until = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
      return Optional.of(positive(Duration.between(now, until)));
    } catch (DateTimeParseException e) {
      return Optional.empty();
    }
  }

  /** GitHub and others: no request is left before the time in seconds since 1970. */
  private static Optional<Duration> untilReset(HttpHeaders headers, Instant now) {
    String reset = headers.getFirst("X-RateLimit-Reset");
    if (!"0".equals(headers.getFirst("X-RateLimit-Remaining"))
        || reset == null
        || !SECONDS.matcher(reset).matches()) {
      return Optional.empty();
    }
    Instant until = Instant.ofEpochSecond(Long.parseLong(reset)).plusSeconds(1);
    return Optional.of(positive(Duration.between(now, until)));
  }

  private static Duration positive(Duration duration) {
    return duration.isNegative() ? Duration.ZERO : duration;
  }
}
