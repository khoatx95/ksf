package com.kbi.factory.domain.model;

import java.util.UUID;

/** Identifies a project. */
public record ProjectId(UUID value) {

  /** A new random identifier. */
  public static ProjectId random() {
    return new ProjectId(UUID.randomUUID());
  }
}
