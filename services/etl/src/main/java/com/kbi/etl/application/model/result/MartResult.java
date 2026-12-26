package com.kbi.etl.application.model.result;

import java.time.Duration;
import java.util.List;

/**
 * What the build says about a mart.
 *
 * @param refreshedWithin how old the published version may become
 * @param failures the tests that keep the new version from being published; empty when it was
 * @param isHeld whether it was not built, because its data does not meet the quality rules
 */
public record MartResult(
    String name,
    String owner,
    Duration refreshedWithin,
    List<String> failures,
    long rows,
    boolean isHeld) {

  /** Copies the failures. */
  public MartResult {
    failures = List.copyOf(failures);
  }
}
