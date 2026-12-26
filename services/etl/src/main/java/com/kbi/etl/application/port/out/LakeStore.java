package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.LakeObject;
import java.util.List;
import java.util.Optional;

/** The object storage of the lake. */
public interface LakeStore {

  /** Stores an object, in place of one with the same key. */
  LakeObject put(String key, byte[] content);

  /** The content of the object. */
  Optional<byte[]> read(String key);

  /** The keys that begin with the prefix, in order. */
  List<String> list(String prefix);

  /** Removes the object; one that does not exist is no error. */
  void delete(String key);
}
