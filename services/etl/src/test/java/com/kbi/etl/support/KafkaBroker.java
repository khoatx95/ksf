package com.kbi.etl.support;

import com.github.dockerjava.api.model.PortBinding;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.jspecify.annotations.Nullable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

/** Kafka at the image of the deployment. Its port stays the same when it is restarted. */
public final class KafkaBroker {

  static final String IMAGE =
      "apache/kafka:4.4.0@sha256:"
          + "833b867a9585a141da455dc2b57431c65cbccb27f11c91f694444cca9f777e0f";
  private static final int PORT = 9092;

  private static @Nullable KafkaBroker shared;

  private final KafkaContainer container;

  private KafkaBroker() {
    int port = freePort();
    container =
        new KafkaContainer(DockerImageName.parse(IMAGE).asCompatibleSubstituteFor("apache/kafka"))
            .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false")
            .withCreateContainerCmdModifier(command ->
                command.withHostConfig(
                    Objects.requireNonNull(command.getHostConfig())
                        .withPortBindings(PortBinding.parse(port + ":" + PORT))));
    container.start();
  }

  /** A port that nothing listens on now. */
  static int freePort() {
    try (ServerSocket socket = new ServerSocket(0)) {
      return socket.getLocalPort();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The broker shared by the tests of one JVM; started on first use. */
  public static synchronized KafkaBroker shared() {
    if (shared == null) {
      shared = new KafkaBroker();
    }
    return shared;
  }

  /** Points the application at this broker. */
  public void register(DynamicPropertyRegistry registry) {
    registry.add("spring.kafka.bootstrap-servers", container::getBootstrapServers);
  }

  /** Stops the broker; what it confirmed stays on its disk. */
  public void stop() {
    container.getDockerClient().stopContainerCmd(container.getContainerId()).withTimeout(30).exec();
  }

  /** Starts it again; it needs a few seconds until it answers. */
  public void start() {
    container.getDockerClient().startContainerCmd(container.getContainerId()).exec();
  }

  /** A consumer without a group that reads what is committed. */
  public KafkaConsumer<String, String> consumer() {
    Map<String, Object> settings =
        Map.of(
            ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
            container.getBootstrapServers(),
            ConsumerConfig.ISOLATION_LEVEL_CONFIG,
            "read_committed",
            ConsumerConfig.MAX_POLL_RECORDS_CONFIG,
            5000);
    return new KafkaConsumer<>(settings, new StringDeserializer(), new StringDeserializer());
  }

  /** Where clients reach the broker. */
  public String address() {
    return container.getBootstrapServers();
  }

  /** The names of the processes of Kafka Streams that share the partitions of the group now. */
  public Set<String> instances(String group) throws Exception {
    try (Admin admin =
        Admin.create(
            Map.<String, Object>of(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, container.getBootstrapServers()))) {
      var groups =
          admin.describeConsumerGroups(List.of(group)).all().get(30, TimeUnit.SECONDS).values();
      return groups.stream()
          .flatMap(description -> description.members().stream())
          .filter(member -> !member.assignment().topicPartitions().isEmpty())
          .map(member -> member.clientId().replaceAll("-StreamThread.*", ""))
          .collect(Collectors.toSet());
    }
  }

  /** A producer that waits for the broker. */
  public KafkaProducer<String, String> producer() {
    return new KafkaProducer<>(
        Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, container.getBootstrapServers()),
        new StringSerializer(),
        new StringSerializer());
  }

  /** A message with its time and headers. */
  public static ProducerRecord<String, String> message(
      String topic, String key, String value, Instant at, Map<String, String> headers) {
    ProducerRecord<String, String> message =
        new ProducerRecord<>(topic, null, at.toEpochMilli(), key, value);
    headers.forEach(
        (name, text) -> message.headers().add(name, text.getBytes(StandardCharsets.UTF_8)));
    return message;
  }

  /** Writes one message, past the service. */
  public void send(String topic, String key, String value, Instant at, Map<String, String> headers)
      throws Exception {
    try (KafkaProducer<String, String> producer = producer()) {
      producer.send(message(topic, key, value, at, headers)).get(30, TimeUnit.SECONDS);
    }
  }

  /** The names of the topics. */
  public Set<String> topics() {
    try (KafkaConsumer<String, String> consumer = consumer()) {
      return consumer.listTopics(Duration.ofSeconds(5)).keySet();
    }
  }

  /** The records of a topic now, by partition and offset. */
  public List<ConsumerRecord<String, String>> records(String topic) {
    List<ConsumerRecord<String, String>> records = new ArrayList<>();
    try (KafkaConsumer<String, String> consumer = consumer()) {
      List<TopicPartition> partitions =
          consumer.partitionsFor(topic).stream()
              .map(info -> new TopicPartition(topic, info.partition()))
              .toList();
      consumer.assign(partitions);
      consumer.seekToBeginning(partitions);
      Map<TopicPartition, Long> ends = consumer.endOffsets(partitions);
      while (ends.entrySet().stream()
          .anyMatch(end -> consumer.position(end.getKey()) < end.getValue())) {
        consumer.poll(Duration.ofMillis(200)).forEach(records::add);
      }
    }
    return records;
  }

  /** The records that a source sent. */
  public List<ConsumerRecord<String, String>> records(String topic, String source) {
    return records(topic).stream()
        .filter(message -> source.equals(header(message, "source")))
        .toList();
  }

  /** The text of a header; empty when it is missing. */
  public static String header(ConsumerRecord<String, String> message, String name) {
    Header header = message.headers().lastHeader(name);
    return header == null ? "" : new String(header.value(), StandardCharsets.UTF_8);
  }
}
