package com.kbi.etl.bootstrap;

import com.kbi.etl.domain.exception.SecretMissingException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.micrometer.observation.ObservationRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Builds the clients of other systems: bounded waits and a circuit breaker (DEC-013 K7). */
public final class HttpClients {

  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
  private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

  private HttpClients() {}

  /** A client of the base address that follows no redirect. */
  public static RestClient restClient(URI base, ObservationRegistry observations) {
    JdkClientHttpRequestFactory requests =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder()
                // No upgrade attempt over plain connections, which some servers answer badly.
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build());
    requests.setReadTimeout(READ_TIMEOUT);
    return RestClient.builder()
        .baseUrl(base.toString())
        .requestFactory(requests)
        .observationRegistry(observations)
        .build();
  }

  /** Opens after half of the last 10 calls failed, and tries again after 30 seconds. */
  public static CircuitBreaker breaker(String name) {
    return CircuitBreaker.of(
        name,
        CircuitBreakerConfig.custom()
            .slidingWindowSize(10)
            .minimumNumberOfCalls(5)
            .failureRateThreshold(50)
            // The other system works; what was asked for is not there.
            .ignoreExceptions(SecretMissingException.class)
            .waitDurationInOpenState(Duration.ofSeconds(30))
            .permittedNumberOfCallsInHalfOpenState(1)
            .build());
  }
}
