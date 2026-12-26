package com.kbi.etl.adapter.in.streaming;

import static org.assertj.core.api.Assertions.assertThatCode;

import com.kbi.etl.application.model.command.ReceivedEvent;
import com.kbi.etl.application.model.result.CleanResult;
import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.application.port.in.CleanEventUseCase;
import com.kbi.etl.domain.model.DatasetName;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.Topology;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EmptyWindowStoreTest {

  private static final DatasetName DEVICES = new DatasetName("devices");

  @TempDir private Path directory;

  @Test
  @DisplayName("PRD-019 AC-004: a dataset without events does not count as corrupted at a restart")
  void opensAgainWithoutEvents() throws IOException {
    // What an instance leaves behind that processed no event of the dataset.
    Files.createDirectories(directory.resolve("test/0_0/processed-devices"));
    Properties settings = new Properties();
    settings.put(StreamsConfig.APPLICATION_ID_CONFIG, "test");
    settings.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "none:1");
    settings.put(StreamsConfig.STATE_DIR_CONFIG, directory.toString());
    settings.put(StreamsConfig.PROCESSING_GUARANTEE_CONFIG, StreamsConfig.EXACTLY_ONCE_V2);
    Topology topology = EventTopology.of(new OneDataset());
    assertThatCode(() -> new TopologyTestDriver(topology, settings).close())
        .doesNotThrowAnyException();
  }

  private static final class OneDataset implements CleanEventUseCase {

    @Override
    public CleanResult clean(
        ReceivedEvent event,
        BiPredicate<String, String> remember,
        BiFunction<DatasetName, String, Optional<String>> references) {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<EventDataset> datasets() {
      return List.of(new EventDataset(DEVICES, "{}", List.of(), null, false, List.of()));
    }
  }
}
