package com.kbi.factory.domain.model;

import java.util.UUID;

/** Identifies a run. */
public record RunId(UUID value) {

  /** A new random identifier. */
  public static RunId random() {
    return new RunId(UUID.randomUUID());
  }
}
