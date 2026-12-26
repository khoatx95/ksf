package com.kbi.etl.adapter.in.streaming;

import java.io.File;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import org.apache.kafka.common.utils.Bytes;
import org.apache.kafka.streams.processor.StateStoreContext;
import org.apache.kafka.streams.state.WindowBytesStoreSupplier;
import org.apache.kafka.streams.state.WindowStore;
import org.apache.kafka.streams.state.internals.OffsetCheckpoint;
import org.jspecify.annotations.Nullable;

/**
 * Window stores on disk that may be empty.
 *
 * <p>Kafka Streams 4.4.0 keeps the offset of a window store in its segments. A store without events
 * has none, so with exactly-once processing it counts as corrupted each time that it is opened. The
 * repair starts a rebalance, which opens such stores again: the partitions of the other datasets
 * may stop for as long as one dataset is without events. Without a segment there is nothing in the
 * store that may be uncommitted, so it is as good as new. {@code EmptyWindowStoreTest} fails
 * without this class; remove it when Kafka Streams passes that test itself.
 */
record WindowStoreSupplier(WindowBytesStoreSupplier supplier) implements WindowBytesStoreSupplier {

  @Override
  public String name() {
    return supplier.name();
  }

  @Override
  @SuppressWarnings("unchecked")
  public WindowStore<Bytes, byte[]> get() {
    return (WindowStore<Bytes, byte[]>)
        Proxy.newProxyInstance(
            WindowStore.class.getClassLoader(),
            new Class<?>[] {WindowStore.class},
            new Handler(supplier.get()));
  }

  @Override
  public String metricsScope() {
    return supplier.metricsScope();
  }

  @Override
  public long segmentIntervalMs() {
    return supplier.segmentIntervalMs();
  }

  @Override
  public long windowSize() {
    return supplier.windowSize();
  }

  @Override
  public boolean retainDuplicates() {
    return supplier.retainDuplicates();
  }

  @Override
  public long retentionPeriod() {
    return supplier.retentionPeriod();
  }

  /** Passes every call on, and only answers for the offset of a store without segments. */
  private static final class Handler implements InvocationHandler {

    private final WindowStore<Bytes, byte[]> store;
    private boolean isEmpty;

    Handler(WindowStore<Bytes, byte[]> store) {
      this.store = store;
    }

    @Override
    public @Nullable Object invoke(Object proxy, Method method, Object @Nullable [] arguments)
        throws Throwable {
      Object result;
      try {
        result = method.invoke(store, arguments);
      } catch (InvocationTargetException e) {
        throw e.getTargetException();
      }
      if (arguments != null && arguments[0] instanceof StateStoreContext context) {
        opened(context);
      }
      return result == null && isEmpty && method.getName().equals("committedOffset")
          ? (Object) OffsetCheckpoint.OFFSET_UNKNOWN
          : result;
    }

    private void opened(StateStoreContext context) {
      String[] segments = new File(context.stateDir(), store.name()).list();
      isEmpty = segments == null || segments.length == 0;
    }
  }
}
