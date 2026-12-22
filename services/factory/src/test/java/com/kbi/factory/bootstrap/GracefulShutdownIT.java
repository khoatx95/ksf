package com.kbi.factory.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.factory.support.Database;
import com.kbi.factory.support.ObjectStorage;
import com.kbi.factory.support.TokenIssuer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;

/** A request in flight when the service stops still completes (STD-REL-07). */
@ExtendWith(OutputCaptureExtension.class)
class GracefulShutdownIT {

  private int port;

  /** An application of its own, because the test stops it. */
  private ConfigurableApplicationContext start() {
    List<String> arguments =
        new ArrayList<>(List.of("--server.port=0", "--factory.features.projects=true"));
    DynamicPropertyRegistry registry =
        (name, value) -> arguments.add("--" + name + "=" + value.get());
    Database.shared().register(registry);
    TokenIssuer.shared().register(registry);
    ObjectStorage.shared().register(registry);
    ConfigurableApplicationContext context =
        new SpringApplicationBuilder(FactoryApplication.class)
            .run(arguments.toArray(String[]::new));
    port = Integer.parseInt(context.getEnvironment().getRequiredProperty("local.server.port"));
    return context;
  }

  private HttpRequest.Builder request(String path, String token) {
    return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
        .header("Authorization", "Bearer " + token)
        .header("Content-Type", "application/json");
  }

  @Test
  @Tag("RESOURCE-006")
  void finishesTheRequestInFlightBeforeStopping(CapturedOutput output) throws Exception {
    Database database = Database.shared();
    String token = TokenIssuer.shared().token("shutdown-admin");
    try (ConfigurableApplicationContext context = start();
        HttpClient client = HttpClient.newHttpClient();
        Connection blocker = database.asOwner()) {
      HttpResponse<String> created =
          client.send(
              request("/v1/projects", token)
                  .POST(
                      HttpRequest.BodyPublishers.ofString(
                          "{\"name\":\"shutdown-" + UUID.randomUUID() + "\"}"))
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      String location = created.headers().firstValue("Location").orElseThrow();
      String id = location.substring(location.lastIndexOf('/') + 1);

      // The row lock holds the next change until the test releases it.
      blocker.setAutoCommit(false);
      try (Statement lock = blocker.createStatement()) {
        lock.execute("select 1 from project where id = '" + id + "' for update");
      }
      CompletableFuture<HttpResponse<String>> inFlight =
          client.sendAsync(
              request(location, token)
                  .method(
                      "PATCH",
                      HttpRequest.BodyPublishers.ofString(
                          "{\"version\":0,\"requiresSecondApprover\":true}"))
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() ->
              database.count("select count(*) from pg_stat_activity where wait_event_type = 'Lock'")
                  > 0);

      final CompletableFuture<Void> closing = CompletableFuture.runAsync(context::close);
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() -> output.getAll().contains("Commencing graceful shutdown"));
      assertThat(inFlight).isNotDone();
      blocker.commit();

      assertThat(inFlight.get(20, TimeUnit.SECONDS).statusCode()).isEqualTo(200);
      closing.get(30, TimeUnit.SECONDS);
    }
  }
}
