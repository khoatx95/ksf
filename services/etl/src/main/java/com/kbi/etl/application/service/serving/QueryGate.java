package com.kbi.etl.application.service.serving;

import com.kbi.etl.application.model.identity.DataClient;
import com.kbi.etl.application.port.in.AdmitQueryUseCase;
import com.kbi.etl.application.port.out.RequestRates;
import com.kbi.etl.application.port.out.ServingMetrics;
import com.kbi.etl.domain.exception.InvalidRequestException;
import com.kbi.etl.domain.exception.RateLimitedException;
import java.time.Duration;

/** Holds each client to its rate, and each query to a depth and a cost. */
public final class QueryGate implements AdmitQueryUseCase {

  private final RequestRates rates;
  private final ServingMetrics metrics;
  private final Limits limits;

  /** What is allowed. */
  public record Limits(int requestsPerMinute, int depth, int cost) {}

  /** Refuses above the limits. */
  public QueryGate(RequestRates rates, ServingMetrics metrics, Limits limits) {
    this.rates = rates;
    this.metrics = metrics;
    this.limits = limits;
  }

  @Override
  public void admit(DataClient client) {
    Duration wait = rates.take(client.name(), limits.requestsPerMinute());
    if (wait.isPositive()) {
      metrics.refused("rate-limited");
      throw new RateLimitedException(wait);
    }
  }

  @Override
  public void admit(int depth, int cost) {
    if (depth > limits.depth()) {
      metrics.refused("too-deep");
      throw new InvalidRequestException(
          "QUERY_TOO_DEEP", "The query has more than " + limits.depth() + " levels");
    }
    if (cost > limits.cost()) {
      metrics.refused("too-costly");
      throw new InvalidRequestException(
          "QUERY_TOO_COSTLY", "The query costs " + cost + " of at most " + limits.cost());
    }
  }
}
