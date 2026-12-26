package com.kbi.etl.support;

import com.kbi.etl.adapter.in.streaming.StreamRunner;
import com.kbi.etl.adapter.in.streaming.StreamSettings;
import com.kbi.etl.adapter.out.contract.AsyncApiTopics;
import com.kbi.etl.adapter.out.json.JacksonEventFormats;
import com.kbi.etl.adapter.out.metrics.MicrometerStreamMetrics;
import com.kbi.etl.adapter.out.validation.JsonSchemaChecks;
import com.kbi.etl.application.port.in.PrepareTopicsUseCase;
import com.kbi.etl.application.service.events.EventCleaner;
import com.kbi.etl.application.service.events.SchemaVersions;
import com.kbi.etl.application.service.ports.StreamPorts;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

/** The stream processor alone in a process of its own, which a test can kill. */
public final class StreamProcess {

  /** What its members of the group are called. */
  public static final String NAME = "another-instance";

  private StreamProcess() {}

  /** Runs until the process is killed; the arguments are the brokers and the state directory. */
  public static void main(String[] arguments) throws Exception {
    AsyncApiTopics contract =
        new AsyncApiTopics(
            new ClassPathResource("contract/asyncapi.yaml"), JsonMapper.builder().build());
    PrepareTopicsUseCase topics =
        new PrepareTopicsUseCase() {
          @Override
          public void prepare() {
            // The application of the test did.
          }

          @Override
          public boolean isReady() {
            return true;
          }
        };
    try (StreamRunner runner =
        new StreamRunner(
            new EventCleaner(
                new StreamPorts(
                    contract,
                    new JsonSchemaChecks(),
                    new JacksonEventFormats(),
                    new MicrometerStreamMetrics(new SimpleMeterRegistry())),
                new SchemaVersions(),
                Clock.systemUTC()),
            topics,
            new StreamSettings(
                Map.of(
                    ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                    arguments[0],
                    ConsumerConfig.CLIENT_ID_CONFIG,
                    NAME),
                arguments[1],
                2,
                1))) {
      runner.check();
      new CountDownLatch(1).await();
    }
  }

  /** Starts the process. */
  public static Process start(String brokers, Path directory) throws IOException {
    return new ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-Xmx256m",
            "-cp",
            System.getProperty("java.class.path"),
            StreamProcess.class.getName(),
            brokers,
            directory.toString())
        .redirectErrorStream(true)
        .redirectOutput(directory.resolveSibling(directory.getFileName() + ".log").toFile())
        .start();
  }
}
