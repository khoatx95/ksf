package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.LakeObject;
import com.kbi.etl.application.model.result.StoredObject;
import java.util.List;
import java.util.Optional;

/** The object storage of the lake. */
public interface LakeStore {

  /** Stores an object, in place of one with the same key. */
  LakeObject put(String key, byte[] content);

  /** Stores an object unless the key is taken; tells whether it did. */
  boolean putNew(String key, byte[] content);

  /** What a list and a manifest say about the content. */
  LakeObject describe(String key, byte[] content);

  /** The content of the object. */
  Optional<byte[]> read(String key);

  /** The keys that begin with the prefix, in order. */
  List<String> list(String prefix);

  /** The objects whose keys begin with the prefix, in order of the keys. */
  List<StoredObject> objects(String prefix);

  /** Removes the object; one that does not exist is no error. */
  void delete(String key);
}
