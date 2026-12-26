package com.kbi.etl.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.etl.support.Database;
import com.kbi.etl.support.Infrastructure;
import com.kbi.etl.support.TokenIssuer;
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
        new ArrayList<>(
            List.of(
                "--server.port=0",
                "--etl.features.source-registry=true",
                "--etl.sources.allowed-hosts=api.example.com"));
    DynamicPropertyRegistry registry =
        (name, value) -> arguments.add("--" + name + "=" + value.get());
    Infrastructure.register(registry);
    ConfigurableApplicationContext context =
        new SpringApplicationBuilder(EtlApplication.class).run(arguments.toArray(String[]::new));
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
    String token = TokenIssuer.shared().token("shutdown-admin", "administrator");
    String name = "shutdown-x" + UUID.randomUUID().toString().substring(0, 8);
    String definition =
        """
        {"type":"REST_API","endpoint":"https://api.example.com/v1/orders","dataset":"orders",
          "owner":"data-team@example.com","classification":"INTERNAL","enabled":true}
        """;
    try (ConfigurableApplicationContext context = start();
        HttpClient client = HttpClient.newHttpClient();
        Connection blocker = database.asOwner()) {
      HttpResponse<String> created =
          client.send(
              request("/v1/sources", token)
                  .POST(
                      HttpRequest.BodyPublishers.ofString(
                          "{\"name\":\"" + name + "\",\"definition\":" + definition + "}"))
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      String location = created.headers().firstValue("Location").orElseThrow();

      // The row lock holds the next change until the test releases it.
      blocker.setAutoCommit(false);
      try (Statement lock = blocker.createStatement()) {
        lock.execute("select 1 from source where source_name = '" + name + "' for update");
      }
      CompletableFuture<HttpResponse<String>> inFlight =
          client.sendAsync(
              request(location, token)
                  .method(
                      "PUT",
                      HttpRequest.BodyPublishers.ofString(
                          "{\"version\":1,\"definition\":" + definition + "}"))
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
