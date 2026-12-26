package com.kbi.etl.adapter.in.streaming;

import java.util.Objects;
import org.apache.kafka.streams.processor.api.Processor;
import org.apache.kafka.streams.processor.api.ProcessorContext;
import org.apache.kafka.streams.processor.api.Record;
import org.apache.kafka.streams.state.KeyValueStore;
import org.jspecify.annotations.Nullable;

/** Keeps the latest record for each key; a record without a value removes its key. */
final class ReferenceProcessor implements Processor<String, byte[], Void, Void> {

  private final String storeName;
  private @Nullable KeyValueStore<String, byte[]> store;

  ReferenceProcessor(String storeName) {
    this.storeName = storeName;
  }

  @Override
  public void init(ProcessorContext<Void, Void> context) {
    store = context.getStateStore(storeName);
  }

  @Override
  public void process(Record<String, byte[]> message) {
    if (message.key() != null) {
      Objects.requireNonNull(store).put(message.key(), message.value());
    }
  }
}
