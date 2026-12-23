package com.kbi.factory.domain.model;

import java.util.UUID;

/** The secret that shows its bearer holds a claim; a submission must present it (PRD-004). */
public record ClaimId(UUID value) {

  /** A new claim ID that cannot be guessed. */
  public static ClaimId random() {
    return new ClaimId(UUID.randomUUID());
  }

  /** Never written to a log with its value. */
  @Override
  public String toString() {
    return "ClaimId[hidden]";
  }
}
