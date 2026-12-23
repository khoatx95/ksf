package com.kbi.factory.adapter.in.web.filter;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kbi.factory.adapter.in.web.error.ProblemWriter;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * At most {@code requestsPerMinute} requests per client address and minute, on this instance
 * (PRD-004 NFR-003). The address is the connection's peer: no forwarding header is trusted.
 */
public final class RateLimitFilter extends OncePerRequestFilter {

  private static final Logger LOG = LoggerFactory.getLogger(RateLimitFilter.class);

  private static final Duration WINDOW = Duration.ofMinutes(1);

  /** More addresses than this within a window start over. */
  private static final int MAX_ADDRESSES = 10_000;

  private final Cache<String, Bucket> buckets;
  private final int requestsPerMinute;
  private final TimeMeter time;
  private final ProblemWriter writer;

  /** Limits each address, measuring time with {@code time}. */
  public RateLimitFilter(int requestsPerMinute, TimeMeter time, ProblemWriter writer) {
    this.requestsPerMinute = requestsPerMinute;
    this.time = time;
    this.writer = writer;
    // A bucket idle for two windows is full again, so dropping it changes nothing.
    this.buckets =
        Caffeine.newBuilder()
            .maximumSize(MAX_ADDRESSES)
            .expireAfterAccess(WINDOW.multipliedBy(2))
            .build();
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Bucket bucket =
        Objects.requireNonNull(buckets.get(request.getRemoteAddr(), address -> newBucket()));
    ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
    if (probe.isConsumed()) {
      chain.doFilter(request, response);
      return;
    }
    long wait = TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()) + 1;
    LOG.atInfo()
        .addKeyValue("security.event", "rate_limited")
        .addKeyValue("url.path", request.getRequestURI())
        .log("security event");
    response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(wait));
    writer.write(response, HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many requests");
  }

  private Bucket newBucket() {
    return Bucket.builder()
        .addLimit(
            limit -> limit.capacity(requestsPerMinute).refillIntervally(requestsPerMinute, WINDOW))
        .withCustomTimePrecision(time)
        .build();
  }
}
