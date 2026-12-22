package com.kbi.factory.domain.model;

import java.util.UUID;

/** Identifies an artifact. */
public record ArtifactId(UUID value) {

  /** A new random identifier. */
  public static ArtifactId random() {
    return new ArtifactId(UUID.randomUUID());
  }
}
