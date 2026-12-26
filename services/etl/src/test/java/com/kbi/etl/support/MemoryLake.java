package com.kbi.etl.support;

import com.kbi.etl.application.model.result.LakeObject;
import com.kbi.etl.application.model.result.StoredObject;
import com.kbi.etl.application.port.out.LakeStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentSkipListMap;

/** A lake in memory, whose clock the test sets. */
public final class MemoryLake implements LakeStore {

  /** An object with its time, which others see together. */
  private static final class Stored {

    private final byte[] content;
    private final Instant modifiedAt;

    Stored(byte[] content, Instant modifiedAt) {
      this.content = content;
      this.modifiedAt = modifiedAt;
    }
  }

  private final Map<String, Stored> objects = new ConcurrentSkipListMap<>();
  private final Clock clock;

  /** An empty lake. */
  public MemoryLake(Clock clock) {
    this.clock = clock;
  }

  @Override
  public LakeObject put(String key, byte[] content) {
    objects.put(key, new Stored(content, clock.instant()));
    return describe(key, content);
  }

  @Override
  public boolean putNew(String key, byte[] content) {
    return objects.putIfAbsent(key, new Stored(content, clock.instant())) == null;
  }

  @Override
  public LakeObject describe(String key, byte[] content) {
    try {
      return new LakeObject(
          key,
          content.length,
          HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  @Override
  public Optional<byte[]> read(String key) {
    return Optional.ofNullable(objects.get(key)).map(object -> object.content);
  }

  @Override
  public List<String> list(String prefix) {
    return objects.keySet().stream().filter(key -> key.startsWith(prefix)).toList();
  }

  @Override
  public List<StoredObject> objects(String prefix) {
    return objects.entrySet().stream()
        .filter(object -> object.getKey().startsWith(prefix))
        .map(object ->
            new StoredObject(
                object.getKey(), object.getValue().content.length, object.getValue().modifiedAt))
        .toList();
  }

  @Override
  public void delete(String key) {
    objects.remove(key);
  }

  /** Copies all objects below the prefix into the folder. */
  public void copyTo(Path folder, String prefix) throws IOException {
    for (String key : list(prefix)) {
      Path file = folder.resolve(key);
      Files.createDirectories(file.getParent());
      Files.write(file, Objects.requireNonNull(objects.get(key)).content);
    }
  }
}
