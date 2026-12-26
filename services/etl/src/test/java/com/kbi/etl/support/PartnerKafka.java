package com.kbi.etl.support;

import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/** The Kafka of a partner: TLS, and a user with a password. */
public final class PartnerKafka implements AutoCloseable {

  /** The user that may read. */
  public static final String USER = "kbi";

  /** The password of the user. */
  public static final String PASSWORD = UUID.randomUUID().toString();

  private final int secured = KafkaBroker.freePort();
  private final int plain = KafkaBroker.freePort();
  private final GenericContainer<?> container;

  /** Starts it without topics. */
  public PartnerKafka() {
    String settings =
        """
        process.roles=broker,controller
        node.id=1
        controller.quorum.voters=1@localhost:%3$d
        controller.listener.names=CONTROLLER
        listeners=PLAIN://localhost:%2$d,SECURED://localhost:%1$d,CONTROLLER://localhost:%3$d
        inter.broker.listener.name=PLAIN
        listener.security.protocol.map=PLAIN:PLAINTEXT,SECURED:SASL_SSL,CONTROLLER:PLAINTEXT
        sasl.enabled.mechanisms=SCRAM-SHA-512
        listener.name.secured.scram-sha-512.sasl.jaas.config=\
        org.apache.kafka.common.security.scram.ScramLoginModule required;
        ssl.keystore.type=PKCS12
        ssl.keystore.location=/tmp/store.p12
        ssl.keystore.password=%4$s
        ssl.key.password=%4$s
        offsets.topic.replication.factor=1
        transaction.state.log.replication.factor=1
        transaction.state.log.min.isr=1
        log.dirs=/tmp/partner
        """
            .formatted(secured, plain, KafkaBroker.freePort(), StubSource.storePassword());
    container =
        new GenericContainer<>(DockerImageName.parse(KafkaBroker.IMAGE))
            .withNetworkMode("host")
            .withCopyToContainer(Transferable.of(settings), "/tmp/partner.properties")
            .withCopyFileToContainer(
                MountableFile.forHostPath(StubSource.store(), 0644), "/tmp/store.p12")
            .withCommand(
                "sh",
                "-c",
                "cd /opt/kafka/bin && ./kafka-storage.sh format -t MkU3OEVBNTcwNTJENDM2Qk"
                    + " -c /tmp/partner.properties"
                    + " --add-scram 'SCRAM-SHA-512=[name="
                    + USER
                    + ",password="
                    + PASSWORD
                    + "]' && exec ./kafka-server-start.sh /tmp/partner.properties")
            .waitingFor(Wait.forLogMessage(".*Kafka Server started.*", 1));
    container.start();
  }

  /** The address that a source is registered with. */
  public String endpoint() {
    return "kafka+tls://localhost:" + secured;
  }

  /** Creates topics with two partitions. */
  public void create(String... topics) throws Exception {
    try (Admin admin =
        Admin.create(
            Map.<String, Object>of(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:" + plain))) {
      admin
          .createTopics(
              Arrays.stream(topics).map(name -> new NewTopic(name, 2, (short) 1)).toList())
          .all()
          .get(30, TimeUnit.SECONDS);
    }
  }

  /** Publishes one message with headers. */
  public void send(String topic, String key, String value, Map<String, String> headers)
      throws Exception {
    try (KafkaProducer<String, String> producer =
        new KafkaProducer<>(
            Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:" + plain),
            new StringSerializer(),
            new StringSerializer())) {
      producer
          .send(KafkaBroker.message(topic, key, value, Instant.now(), headers))
          .get(30, TimeUnit.SECONDS);
    }
  }

  @Override
  public void close() {
    container.close();
  }
}
