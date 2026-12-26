package com.kbi.etl.adapter.out.limit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kbi.etl.application.port.out.RequestRates;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import java.time.Duration;
import java.util.Objects;

/** Counts requests in this instance: a client has its rate anew each minute. */
public final class BucketRequestRates implements RequestRates {

  private static final Duration WINDOW = Duration.ofMinutes(1);
  private static final int MAX_CLIENTS = 10_000;

  private final Cache<Client, Bucket> buckets;
  private final TimeMeter time;

  /** Measures time with {@code time}. */
  public BucketRequestRates(TimeMeter time) {
    this.time = time;
    // A bucket idle for two windows is full again, so dropping it changes nothing.
    this.buckets =
        Caffeine.newBuilder()
            .maximumSize(MAX_CLIENTS)
            .expireAfterAccess(WINDOW.multipliedBy(2))
            .build();
  }

  @Override
  public Duration take(String client, int requestsPerMinute) {
    Bucket bucket =
        Objects.requireNonNull(
            buckets.get(new Client(client, requestsPerMinute), key -> bucket(requestsPerMinute)));
    ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
    return probe.isConsumed() ? Duration.ZERO : Duration.ofNanos(probe.getNanosToWaitForRefill());
  }

  private Bucket bucket(int requestsPerMinute) {
    return Bucket.builder()
        .addLimit(
            limit -> limit.capacity(requestsPerMinute).refillIntervally(requestsPerMinute, WINDOW))
        .withCustomTimePrecision(time)
        .build();
  }

  /** A changed rate starts a new bucket. */
  private record Client(String name, int rate) {}
}
