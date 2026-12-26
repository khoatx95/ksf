package com.kbi.etl.bootstrap;

import com.kbi.etl.domain.exception.SecretMissingException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.micrometer.observation.ObservationRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Builds the clients of other systems: bounded waits and a circuit breaker (DEC-013 K7). */
public final class HttpClients {

  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
  private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);
  private static final Duration JOB_TIMEOUT = Duration.ofMinutes(25);
  private static final Duration SOURCE_TIMEOUT = Duration.ofSeconds(60);

  private HttpClients() {}

  /** A client of the base address that follows no redirect. */
  public static RestClient restClient(URI base, ObservationRegistry observations) {
    return RestClient.builder()
        .baseUrl(base.toString())
        .requestFactory(requests(client().build(), READ_TIMEOUT))
        .observationRegistry(observations)
        .build();
  }

  /** A client of a container whose answer comes when a job is done, within the time of a step. */
  public static RestClient jobClient(URI base, String password, ObservationRegistry observations) {
    return RestClient.builder()
        .baseUrl(base.toString())
        .defaultHeaders(headers -> headers.setBearerAuth(password))
        .requestFactory(requests(client().build(), JOB_TIMEOUT))
        .observationRegistry(observations)
        .build();
  }

  /**
   * A client of the registered sources, whose answers may take a minute. It follows no redirect,
   * which could lead away from the operator's list of hosts.
   *
   * @param trusted the certificates to trust instead of the public ones
   */
  public static RestClient sourceClient(
      @Nullable SslBundle trusted, ObservationRegistry observations) {
    HttpClient.Builder client = client();
    if (trusted != null) {
      client.sslContext(trusted.createSslContext());
    }
    return RestClient.builder()
        .requestFactory(requests(client.build(), SOURCE_TIMEOUT))
        .observationRegistry(observations)
        .build();
  }

  private static HttpClient.Builder client() {
    return HttpClient.newBuilder()
        // No upgrade attempt over plain connections, which some servers answer badly.
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(CONNECT_TIMEOUT)
        .followRedirects(HttpClient.Redirect.NEVER);
  }

  private static JdkClientHttpRequestFactory requests(HttpClient client, Duration timeout) {
    JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
    requests.setReadTimeout(timeout);
    return requests;
  }

  /** Opens after half of the last 10 calls failed, and tries again after 30 seconds. */
  public static CircuitBreaker breaker(String name) {
    return breaker(name, Duration.ofSeconds(30));
  }

  /** Opens after half of the last 10 calls failed, and tries again after the pause. */
  public static CircuitBreaker breaker(String name, Duration pause) {
    return CircuitBreaker.of(
        name,
        CircuitBreakerConfig.custom()
            .slidingWindowSize(10)
            .minimumNumberOfCalls(5)
            .failureRateThreshold(50)
            // The other system works; what was asked for is not there.
            .ignoreExceptions(SecretMissingException.class)
            .waitDurationInOpenState(pause)
            .permittedNumberOfCallsInHalfOpenState(1)
            .build());
  }
}
