package com.kbi.etl.adapter.in.streaming;

import java.util.Map;
import org.apache.kafka.streams.state.RocksDBConfigSetter;
import org.rocksdb.BlockBasedTableConfig;
import org.rocksdb.Cache;
import org.rocksdb.LRUCache;
import org.rocksdb.Options;
import org.rocksdb.RocksDB;
import org.rocksdb.WriteBufferManager;

/** Bounds the memory that all state stores of the process use together, outside of Java's heap. */
public final class StreamMemory implements RocksDBConfigSetter {

  private static final long TOTAL = 96L * 1024 * 1024;
  private static final long WRITES = 32L * 1024 * 1024;
  private static final long WRITE_BUFFER = 4L * 1024 * 1024;

  static {
    RocksDB.loadLibrary();
  }

  /** One for the process, never closed: every store shares it. */
  private static final Cache CACHE = new LRUCache(TOTAL);

  private static final WriteBufferManager WRITE_BUFFERS = new WriteBufferManager(WRITES, CACHE);

  @Override
  public void setConfig(String storeName, Options options, Map<String, Object> configs) {
    BlockBasedTableConfig table = (BlockBasedTableConfig) options.tableFormatConfig();
    table.setBlockCache(CACHE);
    table.setCacheIndexAndFilterBlocks(true);
    options.setTableFormatConfig(table);
    options.setWriteBufferManager(WRITE_BUFFERS);
    options.setWriteBufferSize(WRITE_BUFFER);
    options.setMaxWriteBufferNumber(2);
  }

  @Override
  public void close(String storeName, Options options) {
    // The cache and the write buffers belong to all stores.
  }
}
