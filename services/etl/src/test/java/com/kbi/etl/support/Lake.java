package com.kbi.etl.support;

import static org.awaitility.Awaitility.await;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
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
import software.amazon.awssdk.services.s3.model.S3Object;

/** The object storage of the lake: the engine of the local deployment, with the same rights. */
public final class Lake {

  private static final String IMAGE =
      "chrislusf/seaweedfs:4.59@sha256:"
          + "99e4fa17c0e5e449e75faa67957a6216b4c342f9c5ab868474c25d5f028c3aef";
  private static final String BUCKET = "etl-lake";
  private static final int PORT = 8333;
  private static final String ACCESS_KEY = "test-" + UUID.randomUUID();
  private static final String SECRET_KEY = UUID.randomUUID().toString();

  private static @Nullable Lake shared;

  private final GenericContainer<?> container;
  private final S3Client client;

  private Lake() {
    String identities =
        """
        {"identities":[{"name":"etl","credentials":[{"accessKey":"%s","secretKey":"%s"}],
          "actions":["Read:etl-lake","Write:etl-lake","List:etl-lake"]}]}
        """
            .formatted(ACCESS_KEY, SECRET_KEY);
    container =
        new GenericContainer<>(DockerImageName.parse(IMAGE))
            .withCopyToContainer(Transferable.of(identities, 0444), "/etc/s3.json")
            .withCommand(
                "server", "-dir=/data", "-master.telemetry=false", "-s3", "-s3.config=/etc/s3.json")
            .withExposedPorts(PORT)
            .waitingFor(Wait.forHttp("/healthz").forPort(PORT));
    container.start();
    client =
        S3Client.builder()
            .endpointOverride(URI.create(endpoint()))
            .region(Region.US_EAST_1)
            .credentialsProvider(
                StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(ACCESS_KEY, SECRET_KEY)))
            .forcePathStyle(true)
            .httpClientBuilder(UrlConnectionHttpClient.builder())
            .build();
    await().atMost(Duration.ofSeconds(60)).until(this::createsBucket);
    // The bucket exists before the storage has a volume for it: the first writes may fail.
    await().atMost(Duration.ofSeconds(60)).ignoreExceptions().until(this::takesWrites);
  }

  /** The storage shared by the tests of one JVM; started on first use. */
  public static synchronized Lake shared() {
    if (shared == null) {
      shared = new Lake();
    }
    return shared;
  }

  /** Where its S3 API is. */
  public String endpoint() {
    return "http://" + container.getHost() + ":" + container.getMappedPort(PORT);
  }

  private boolean createsBucket() throws IOException, InterruptedException {
    return container
        .execInContainer("sh", "-c", "echo 's3.bucket.create -name " + BUCKET + "' | weed shell")
        .getStdout()
        .contains("created bucket");
  }

  private boolean takesWrites() {
    client.putObject(
        request -> request.bucket(BUCKET).key("probe"), RequestBody.fromString("probe"));
    client.deleteObject(request -> request.bucket(BUCKET).key("probe"));
    return true;
  }

  /** Points the application at this storage. */
  public void register(DynamicPropertyRegistry registry) {
    registry.add("etl.lake.endpoint", this::endpoint);
    registry.add("etl.lake.access-key", () -> ACCESS_KEY);
    registry.add("etl.lake.secret-key", () -> SECRET_KEY);
  }

  /** What Spark needs to reach this storage. */
  Map<String, String> sparkSettings() {
    return Map.of(
        "ETL_SPARK_LAKE_BUCKET",
        BUCKET,
        "ETL_SPARK_LAKE_ENDPOINT",
        endpoint(),
        "ETL_SPARK_LAKE_ACCESS_KEY",
        ACCESS_KEY,
        "ETL_SPARK_LAKE_SECRET_KEY",
        SECRET_KEY);
  }

  /** Removes all objects below the prefix. */
  public void clear(String prefix) {
    keys(prefix).forEach(key -> client.deleteObject(request -> request.bucket(BUCKET).key(key)));
  }

  /** The keys below the prefix, in order. */
  public List<String> keys(String prefix) {
    return client
        .listObjectsV2Paginator(request -> request.bucket(BUCKET).prefix(prefix))
        .contents()
        .stream()
        .map(S3Object::key)
        .toList();
  }

  /** The content of an object. */
  public byte[] read(String key) {
    return client.getObjectAsBytes(request -> request.bucket(BUCKET).key(key)).asByteArray();
  }

  /** The lines of a compressed text object. */
  public List<String> lines(String key) {
    try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(read(key)))) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Stores an object. */
  public void put(String key, byte[] content) {
    client.putObject(request -> request.bucket(BUCKET).key(key), RequestBody.fromBytes(content));
  }

  /** Stops the storage from answering until {@link #resume}. */
  public void suspend() {
    container.getDockerClient().pauseContainerCmd(container.getContainerId()).exec();
  }

  /** Lets the storage answer again. */
  public void resume() {
    container.getDockerClient().unpauseContainerCmd(container.getContainerId()).exec();
  }
}
