import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Container health check for distroless images, which have no shell or curl (DEC-013 K24). Exits 0
 * when the URL answers with a 2xx status within three seconds, and 1 otherwise.
 *
 * <p>Usage: {@code java -cp /probe HealthProbe http://127.0.0.1:8080/actuator/health/readiness}
 */
public final class HealthProbe {

  private HealthProbe() {}

  /**
   * Probes the URL.
   *
   * @param args the URL to probe
   */
  public static void main(String[] args) {
    try {
      HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
      HttpRequest request =
          HttpRequest.newBuilder(URI.create(args[0])).timeout(Duration.ofSeconds(3)).GET().build();
      int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
      System.exit(status >= 200 && status < 300 ? 0 : 1);
    } catch (Exception e) {
      System.exit(1);
    }
  }
}
