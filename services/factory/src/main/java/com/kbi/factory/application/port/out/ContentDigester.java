package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ContentDigest;

/** Computes content digests. */
public interface ContentDigester {

  /** The SHA-256 digest of the content. */
  ContentDigest digest(Content content);
}
