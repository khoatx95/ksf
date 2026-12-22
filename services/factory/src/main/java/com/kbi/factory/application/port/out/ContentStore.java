package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.Content;
import java.util.Optional;

/** Object storage. Every method fails with a content store error when storage does not answer. */
public interface ContentStore {

  /** Stores the content under the key. */
  void put(String key, Content content);

  /** The content under the key, if there is any. */
  Optional<Content> get(String key);

  /** Removes the content; removing what is not there succeeds. */
  void delete(String key);
}
