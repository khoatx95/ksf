package com.kbi.etl.support;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;

/** Moto, which answers like Amazon Kinesis; it does not check the credential. */
public final class KinesisEmulator implements AutoCloseable {

  private static final String IMAGE =
      "motoserver/moto:5.2.7@sha256:"
          + "9d6a02f85c40484818cece7a5f54cb27ca4a5eabcfe395c8da1462dcd4997219";

  private final int port = KafkaBroker.freePort();
  private final GenericContainer<?> container;

  /** Starts it without streams. */
  public KinesisEmulator() {
    container =
        new GenericContainer<>(DockerImageName.parse(IMAGE))
            .withNetworkMode("host")
            .withCopyToContainer(Transferable.of(StubSource.certificate()), "/tls/cert.pem")
            .withCopyToContainer(Transferable.of(StubSource.privateKey()), "/tls/key.pem")
            .withCommand(
                "-H", "127.0.0.1", "-p", port + "", "-c", "/tls/cert.pem", "-k", "/tls/key.pem")
            .waitingFor(Wait.forLogMessage(".*Running on.*", 1));
    container.start();
  }

  /** The address that a source is registered with. */
  public String endpoint() {
    return "https://localhost:" + port;
  }

  /** Creates a stream with two shards. */
  public void create(String stream) throws Exception {
    call("CreateStream", "{\"StreamName\":\"" + stream + "\",\"ShardCount\":2}");
  }

  /** Puts a record into a stream. */
  public void put(String stream, String partitionKey, String data) throws Exception {
    String encoded = Base64.getEncoder().encodeToString(data.getBytes(StandardCharsets.UTF_8));
    call(
        "PutRecord",
        "{\"StreamName\":\"%s\",\"PartitionKey\":\"%s\",\"Data\":\"%s\"}"
            .formatted(stream, partitionKey, encoded));
  }

  private void call(String action, String body) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(endpoint()))
            .header("Content-Type", "application/x-amz-json-1.1")
            .header("X-Amz-Target", "Kinesis_20131202." + action)
            .header(
                "Authorization",
                "AWS4-HMAC-SHA256 Credential=test/20261226/eu-central-1/kinesis/aws4_request")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    try (HttpClient client = HttpClient.newBuilder().sslContext(StubSource.trusting()).build()) {
      HttpResponse<String> answer = client.send(request, HttpResponse.BodyHandlers.ofString());
      if (answer.statusCode() != 200) {
        throw new IllegalStateException(answer.body());
      }
    }
  }

  @Override
  public void close() {
    container.close();
  }
}
