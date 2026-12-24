package apitests;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * The packaged product, running as its own process. Its database comes from the environment
 * (SPRING_DATASOURCE_URL and, if it needs them, USERNAME and PASSWORD).
 */
final class Product implements AutoCloseable {

  private static final Path JAR = Path.of("..", "target", "app.jar");
  private static final Path LOG = Path.of("target", "product.log");
  private static final Duration START_LIMIT = Duration.ofSeconds(90);

  private final Process process;
  private final String baseUrl;

  private Product(Process process, String baseUrl) {
    this.process = process;
    this.baseUrl = baseUrl;
  }

  static Product start(TestIdentity identity, HttpClient http)
      throws IOException, InterruptedException {
    int port = freePort();
    Files.createDirectories(LOG.getParent());
    ProcessBuilder builder =
        new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-jar",
                JAR.toString(),
                "--server.port=" + port,
                // Only the routes of controllers answer: no file may stand in for one.
                "--spring.web.resources.add-mappings=false")
            .redirectErrorStream(true)
            .redirectOutput(LOG.toFile());
    Map<String, String> environment = builder.environment();
    environment.put("APP_SECURITY_ISSUER", identity.issuer());
    environment.put("APP_SECURITY_JWK_SET_URI", identity.keySetUri());
    environment.put("APP_SECURITY_AUDIENCE", TestIdentity.AUDIENCE);
    Product product = new Product(builder.start(), "http://127.0.0.1:" + port);
    product.awaitHealth(http);
    return product;
  }

  URI uri(String path) {
    return URI.create(baseUrl + path);
  }

  private void awaitHealth(HttpClient http) throws IOException, InterruptedException {
    HttpRequest health = HttpRequest.newBuilder(uri("/actuator/health")).build();
    Instant deadline = Instant.now().plus(START_LIMIT);
    while (process.isAlive() && Instant.now().isBefore(deadline)) {
      try {
        if (http.send(health, HttpResponse.BodyHandlers.discarding()).statusCode() == 200) {
          return;
        }
      } catch (IOException notYetListening) {
        // The product has not opened its port yet.
      }
      TimeUnit.MILLISECONDS.sleep(500);
    }
    close();
    throw new IllegalStateException(
        "The product did not start:\n" + Files.readString(LOG, StandardCharsets.UTF_8));
  }

  private static int freePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      return socket.getLocalPort();
    }
  }

  @Override
  public void close() {
    process.destroy();
  }
}
