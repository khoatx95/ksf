package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.InputVersionKey;
import java.time.Instant;

/** A version without its content, for lists. */
public interface InputVersionSummary {

  /** The key of the row. */
  InputVersionKey getId();

  /** Length of the content. */
  long getSizeBytes();

  /** Digest of the content. */
  String getSha256();

  /** When the version was submitted. */
  Instant getCreatedAt();

  /** Who submitted it. */
  String getCreatedBy();
}
