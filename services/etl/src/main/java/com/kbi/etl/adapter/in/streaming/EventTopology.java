package com.kbi.etl.adapter.in.streaming;

import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.port.in.CleanEventUseCase;
import com.kbi.etl.domain.model.DatasetName;
import java.time.Duration;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.Deserializer;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.common.serialization.Serializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.streams.Topology;
import org.apache.kafka.streams.state.KeyValueStore;
import org.apache.kafka.streams.state.StoreBuilder;
import org.apache.kafka.streams.state.Stores;
import org.apache.kafka.streams.state.WindowStore;

/** From each raw topic to its clean topic and its dead letters. */
final class EventTopology {

  static final Duration WINDOW = Duration.ofHours(24);

  /** Segments of the store are dropped as a whole, so none is dropped too early. */
  private static final Duration KEPT = WINDOW.plusHours(1);

  private static final Deserializer<byte[]> READ = new ByteArrayDeserializer();
  private static final Serializer<byte[]> WRITE = new ByteArraySerializer();

  private EventTopology() {}

  static String processedStore(DatasetName dataset) {
    return "processed-" + dataset.value();
  }

  static String referenceStore(DatasetName dataset) {
    return "reference-" + dataset.value();
  }

  static Topology of(CleanEventUseCase cleaner) {
    Topology topology = new Topology();
    for (EventDataset dataset : cleaner.datasets()) {
      if (dataset.isReference()) {
        addReference(topology, dataset.name());
      }
    }
    for (EventDataset dataset : cleaner.datasets()) {
      addDataset(topology, dataset.name(), cleaner);
    }
    return topology;
  }

  private static void addDataset(
      Topology topology, DatasetName dataset, CleanEventUseCase cleaner) {
    String name = dataset.value();
    String clean = "clean-" + name;
    StoreBuilder<WindowStore<String, byte[]>> processed =
        Stores.windowStoreBuilder(
                new WindowStoreSupplier(
                    Stores.persistentWindowStore(processedStore(dataset), KEPT, WINDOW, false)),
                Serdes.String(),
                Serdes.ByteArray())
            .withCachingDisabled();
    topology
        .addSource("raw-" + name, READ, READ, EventTopic.raw(dataset))
        .addProcessor(clean, () -> new CleaningProcessor(dataset, cleaner), "raw-" + name)
        .addStateStore(processed, clean)
        .addSink(CleaningProcessor.CLEAN + name, EventTopic.clean(dataset), WRITE, WRITE, clean)
        .addSink(CleaningProcessor.DEAD + name, EventTopic.dead(dataset), WRITE, WRITE, clean);
  }

  private static void addReference(Topology topology, DatasetName dataset) {
    String name = dataset.value();
    StoreBuilder<KeyValueStore<String, byte[]>> store =
        Stores.keyValueStoreBuilder(
                Stores.inMemoryKeyValueStore(referenceStore(dataset)),
                Serdes.String(),
                Serdes.ByteArray())
            .withLoggingDisabled();
    topology.addGlobalStore(
        store,
        "table-" + name,
        new StringDeserializer(),
        READ,
        EventTopic.clean(dataset),
        "keep-" + name,
        () -> new ReferenceProcessor(referenceStore(dataset)));
  }
}
