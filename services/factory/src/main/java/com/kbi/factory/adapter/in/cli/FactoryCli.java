package com.kbi.factory.adapter.in.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Starts runs and records merge and CI results from a terminal or a pipeline (PRD-013 FR-007), as
 * the person whose token it is given. It posts to the REST API and prints what that answers.
 */
public final class FactoryCli {

  private static final int DONE = 0;
  private static final int REFUSED = 1;
  private static final int MISUSED = 2;
  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
  private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
  private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");

  private static final String USAGE =
      """
      Usage:
        start  <project-id> --input <version>
        result <project-id> <run-id> merged|closed
        result <project-id> <run-id> check-failed --check <name> --attempt <id>
      The factory's address is read from KBI_FACTORY_URL and your access token from
      KBI_FACTORY_TOKEN, so that no token appears among the arguments.\
      """;

  private final Map<String, String> environment;
  private final PrintStream out;
  private final PrintStream err;

  /** A command line that reads {@code environment} and writes to these streams. */
  public FactoryCli(Map<String, String> environment, PrintStream out, PrintStream err) {
    this.environment = environment;
    this.out = out;
    this.err = err;
  }

  /**
   * Runs the command the words make; the result is the exit code: 0 when done, 1 when refused and 2
   * when misused.
   */
  public int run(List<String> words) {
    HttpRequest request;
    try {
      request = request(CliRequest.of(words));
    } catch (IllegalArgumentException e) {
      err.println(e.getMessage());
      err.println(USAGE);
      return MISUSED;
    }
    try (HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build()) {
      HttpResponse<String> answer = client.send(request, HttpResponse.BodyHandlers.ofString());
      if (answer.statusCode() / 100 == 2) {
        out.println(answer.body());
        return DONE;
      }
      err.println("The factory answered " + answer.statusCode() + ": " + answer.body());
    } catch (IOException e) {
      err.println("The factory could not be reached: " + e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      err.println("Interrupted");
    }
    return REFUSED;
  }

  private HttpRequest request(CliRequest call) {
    String token = required("KBI_FACTORY_TOKEN");
    URI base = URI.create(required("KBI_FACTORY_URL").replaceAll("/+$", ""));
    if (!"https".equals(base.getScheme())
        && !("http".equals(base.getScheme()) && LOCAL_HOSTS.contains(base.getHost()))) {
      throw new IllegalArgumentException(
          "KBI_FACTORY_URL must use https, so that the token is not sent in the clear");
    }
    return HttpRequest.newBuilder(URI.create(base + call.path()))
        .timeout(REQUEST_TIMEOUT)
        .header("Authorization", "Bearer " + token)
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(call.body()))
        .build();
  }

  private String required(String variable) {
    String value = environment.get(variable);
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(variable + " is not set");
    }
    return value.strip();
  }
}
