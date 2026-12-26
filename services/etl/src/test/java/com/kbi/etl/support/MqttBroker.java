package com.kbi.etl.support;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.eclipse.paho.mqttv5.client.MqttClient;
import org.eclipse.paho.mqttv5.client.MqttConnectionOptions;
import org.eclipse.paho.mqttv5.client.persist.MemoryPersistence;
import org.eclipse.paho.mqttv5.common.MqttException;
import org.jspecify.annotations.Nullable;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;

/** Eclipse Mosquitto over TLS, with one user. */
public final class MqttBroker {

  private static final String IMAGE =
      "eclipse-mosquitto:2@sha256:"
          + "fa12172a051310efe5bcb7a6a11b77bd5faacb82cbacd7742aa758bf024fd8e4";
  private static final int PORT = 8883;

  /** The user that may publish and subscribe. */
  public static final String USER = "etl";

  /** The password of the user. */
  public static final String PASSWORD = UUID.randomUUID().toString();

  private static @Nullable MqttBroker shared;

  private final GenericContainer<?> container;

  private MqttBroker() {
    String settings =
        """
        listener 8883
        certfile /tls/cert.pem
        keyfile /tls/key.pem
        password_file /tmp/users
        allow_anonymous false
        log_type all
        """;
    container =
        new GenericContainer<>(DockerImageName.parse(IMAGE))
            .withCopyToContainer(Transferable.of(settings), "/tls/mosquitto.conf")
            .withCopyToContainer(Transferable.of(StubSource.certificate()), "/tls/cert.pem")
            .withCopyToContainer(Transferable.of(StubSource.privateKey()), "/tls/key.pem")
            .withCommand(
                "sh",
                "-c",
                "mosquitto_passwd -c -b /tmp/users "
                    + USER
                    + " "
                    + PASSWORD
                    + " && chmod 644 /tmp/users && exec mosquitto -c /tls/mosquitto.conf")
            .withExposedPorts(PORT)
            .waitingFor(Wait.forLogMessage(".*running.*", 1));
    container.start();
  }

  /** The broker shared by the tests of one JVM; started on first use. */
  public static synchronized MqttBroker shared() {
    if (shared == null) {
      shared = new MqttBroker();
    }
    return shared;
  }

  /** The address that a source is registered with. */
  public String endpoint() {
    return "mqtts://localhost:" + container.getMappedPort(PORT);
  }

  /** Publishes messages at least once, one after the other. */
  public void publish(String topic, byte[]... messages) {
    try {
      final MqttClient client =
          new MqttClient(
              endpoint().replace("mqtts:", "ssl:"),
              "publisher-" + UUID.randomUUID(),
              new MemoryPersistence());
      MqttConnectionOptions options = new MqttConnectionOptions();
      options.setUserName(USER);
      options.setPassword(PASSWORD.getBytes(StandardCharsets.UTF_8));
      options.setSocketFactory(StubSource.trusting().getSocketFactory());
      client.connect(options);
      for (byte[] message : messages) {
        client.publish(topic, message, 1, false);
      }
      client.disconnect();
      client.close();
    } catch (MqttException e) {
      throw new IllegalStateException(e);
    }
  }

  /** How many lines of the broker's log have both texts. */
  public long logged(String first, String second) {
    return container
        .getLogs()
        .lines()
        .filter(line -> line.contains(first) && line.contains(second))
        .count();
  }
}
