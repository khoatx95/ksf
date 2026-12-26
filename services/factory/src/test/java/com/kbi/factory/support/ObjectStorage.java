package com.kbi.factory.support;

import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * The object storage of the integration tests: the engine of the local deployment at a pinned
 * image, with the same rights for the service's key as there.
 */
public final class ObjectStorage {

  public static final String IMAGE =
      "chrislusf/seaweedfs:4.59@sha256:"
          + "99e4fa17c0e5e449e75faa67957a6216b4c342f9c5ab868474c25d5f028c3aef";
  public static final String BUCKET = "factory-artifacts";

  private static final int S3_PORT = 8333;
  private static final String ACCESS_KEY = "test-" + UUID.randomUUID();
  private static final String SECRET_KEY = UUID.randomUUID().toString();

  private static @Nullable ObjectStorage shared;

  private final GenericContainer<?> container;
  private final StallableRelay relay;

  private ObjectStorage() {
    String identities =
        "{\"identities\":[{\"name\":\"factory\",\"credentials\":[{\"accessKey\":\""
            + ACCESS_KEY
            + "\",\"secretKey\":\""
            + SECRET_KEY
            + "\"}],\"actions\":[\"Read:factory-artifacts\",\"Write:factory-artifacts\","
            + "\"List:factory-artifacts\"]}]}";
    container =
        new GenericContainer<>(DockerImageName.parse(IMAGE))
            .withCopyToContainer(Transferable.of(identities, 0444), "/etc/s3.json")
            .withCommand(
                "server", "-dir=/data", "-master.telemetry=false", "-s3", "-s3.config=/etc/s3.json")
            .withExposedPorts(S3_PORT)
            .waitingFor(Wait.forHttp("/healthz").forPort(S3_PORT));
    container.start();
    relay = new StallableRelay(container.getHost(), container.getMappedPort(S3_PORT));
    await().atMost(Duration.ofSeconds(60)).until(this::createsBucket);
    // The bucket exists before the storage has a volume for it: the first writes may fail.
    await().atMost(Duration.ofSeconds(60)).ignoreExceptions().until(this::takesWrites);
  }

  private String endpoint() {
    return "http://localhost:" + relay.port();
  }

  /** The storage shared by the tests of one JVM; started on first use. */
  public static synchronized ObjectStorage shared() {
    if (shared == null) {
      shared = new ObjectStorage();
    }
    return shared;
  }

  /** Points the application at this storage. */
  public void register(DynamicPropertyRegistry registry) {
    registry.add("factory.storage.endpoint", this::endpoint);
    registry.add("factory.storage.access-key", () -> ACCESS_KEY);
    registry.add("factory.storage.secret-key", () -> SECRET_KEY);
  }

  /**
   * Cuts the storage off: connections are accepted and nothing is answered. The engine itself is
   * not frozen: all tests share it, and reads have failed after it was.
   */
  public void pause() {
    relay.pause();
  }

  /** Lets the storage answer again, at once. */
  public void unpause() {
    relay.unpause();
  }

  /** Writes and removes one object, as the application would. */
  private boolean takesWrites() {
    try (S3Client client =
        S3Client.builder()
            .endpointOverride(URI.create(endpoint()))
            .region(Region.US_EAST_1)
            .credentialsProvider(
                StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(ACCESS_KEY, SECRET_KEY)))
            .forcePathStyle(true)
            .httpClientBuilder(UrlConnectionHttpClient.builder())
            .build()) {
      client.putObject(
          request -> request.bucket(BUCKET).key("probe"), RequestBody.fromString("probe"));
      client.deleteObject(request -> request.bucket(BUCKET).key("probe"));
      return true;
    }
  }

  private boolean createsBucket() throws IOException, InterruptedException {
    return container
        .execInContainer("sh", "-c", "echo 's3.bucket.create -name " + BUCKET + "' | weed shell")
        .getStdout()
        .contains("created bucket");
  }
}
