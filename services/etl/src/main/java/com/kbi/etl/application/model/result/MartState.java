package com.kbi.etl.application.model.result;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A mart as readers find it.
 *
 * @param refreshedAt when its version was published; null when none ever was
 * @param failures why the last build did not replace it; empty when it did
 */
public record MartState(
    String name,
    String owner,
    Duration refreshedWithin,
    @Nullable Instant refreshedAt,
    long rows,
    List<String> failures) {

  /** Copies the failures. */
  public MartState {
    failures = List.copyOf(failures);
  }

  /** Whether its readers see data that is older than its limit. */
  public boolean isOverdue(Instant now) {
    return refreshedAt == null || refreshedAt.plus(refreshedWithin).isBefore(now);
  }
}
