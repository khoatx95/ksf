package com.kbi.etl.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.testcontainers.containers.BindMode;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/** Kafka Connect as in the deployment: its settings and the plugins that connect/ builds. */
public final class ConnectWorker {

  private static @Nullable ConnectWorker shared;

  private final int port = KafkaBroker.freePort();
  private final GenericContainer<?> container;

  private ConnectWorker() {
    Path plugins = Path.of("connect", "target", "plugins").toAbsolutePath();
    if (!Files.isDirectory(plugins)) {
      throw new IllegalStateException("Build the plugins first: cd connect && ../mvnw package");
    }
    container =
        new GenericContainer<>(DockerImageName.parse(KafkaBroker.IMAGE))
            // The addresses of the sources mean the same here and in the service.
            .withNetworkMode("host")
            .withFileSystemBind(plugins.toString(), "/plugins/etl", BindMode.READ_ONLY)
            .withCopyToContainer(Transferable.of(settings()), "/etc/connect.properties")
            .withCopyFileToContainer(
                MountableFile.forHostPath(StubSource.store(), 0644), "/etc/trusted.p12")
            .withEnv("ETL_CONNECT_LISTENER", url())
            .withEnv("ETL_CONNECT_BOOTSTRAP_SERVERS", KafkaBroker.shared().address())
            .withEnv("ETL_CONNECT_VAULT_ADDRESS", VaultServer.shared().url())
            .withEnv("ETL_CONNECT_VAULT_SECRET_ID", VaultServer.shared().connectSecretId())
            .withEnv(
                "KAFKA_OPTS",
                "-Djavax.net.ssl.trustStore=/etc/trusted.p12 -Djavax.net.ssl.trustStorePassword="
                    + StubSource.storePassword()
                    // The emulator of Kinesis only knows JSON.
                    + " -Daws.cborEnabled=false")
            .withEnv("KAFKA_HEAP_OPTS", "-Xmx768m")
            .withCreateContainerCmdModifier(
                command -> command.withEntrypoint("/opt/kafka/bin/connect-distributed.sh"))
            .withCommand("/etc/connect.properties")
            .waitingFor(
                Wait.forLogMessage(".*Finished starting connectors and tasks.*", 1)
                    .withStartupTimeout(Duration.ofMinutes(3)));
    container.start();
  }

  private String settings() {
    try {
      return Files.readString(Path.of("connect", "worker.properties"));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The worker shared by the tests of one JVM; started on first use. */
  public static synchronized ConnectWorker shared() {
    if (shared == null) {
      shared = new ConnectWorker();
    }
    return shared;
  }

  /** The address of its REST API. */
  public String url() {
    return "http://localhost:" + port;
  }

  /** Kills the worker in the middle of its work. */
  public void kill() {
    container.getDockerClient().killContainerCmd(container.getContainerId()).exec();
  }

  /** Starts it again. */
  public void start() {
    container.getDockerClient().startContainerCmd(container.getContainerId()).exec();
  }

  /** What it logged. */
  public String logs() {
    return container.getLogs();
  }
}
