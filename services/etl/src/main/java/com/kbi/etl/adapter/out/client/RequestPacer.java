package com.kbi.etl.adapter.out.client;

import com.kbi.etl.domain.exception.StepFailedException;
import java.time.Duration;
import java.util.function.LongSupplier;

/** Spaces the requests to one source, and stops them while the source asks for a pause. */
final class RequestPacer {

  /** Waits; replaced in tests. */
  interface Sleeper {
    void sleep(Duration duration) throws InterruptedException;
  }

  private static final Duration MAX_WAIT = Duration.ofMinutes(10);

  private final LongSupplier nanos;
  private final Sleeper sleeper;
  private long nextSlot;
  private long blockedUntil;

  RequestPacer(LongSupplier nanos, Sleeper sleeper) {
    this.nanos = nanos;
    this.sleeper = sleeper;
    this.nextSlot = nanos.getAsLong();
    this.blockedUntil = nextSlot;
  }

  /** Returns when the next request may go; refuses to hold a worker for long. */
  void await(int requestsPerMinute) throws InterruptedException {
    long wait = reserve(Duration.ofMinutes(1).toNanos() / requestsPerMinute);
    while (wait > 0) {
      if (wait > MAX_WAIT.toNanos()) {
        throw new StepFailedException("The source allows no request for over 10 minutes", null);
      }
      sleeper.sleep(Duration.ofNanos(wait));
      wait = reserve(Duration.ofMinutes(1).toNanos() / requestsPerMinute);
    }
  }

  /** Takes the slot when it is free, or tells how long to wait before asking again. */
  private synchronized long reserve(long interval) {
    long now = nanos.getAsLong();
    long wait = Math.max(blockedUntil - now, nextSlot - now);
    if (wait <= 0) {
      nextSlot = now + interval;
    }
    return wait;
  }

  /** Lets no request go for the duration. */
  synchronized void pause(Duration duration) {
    blockedUntil = Math.max(blockedUntil, nanos.getAsLong() + duration.toNanos());
  }
}
