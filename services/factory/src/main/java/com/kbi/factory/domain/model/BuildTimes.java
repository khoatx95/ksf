package com.kbi.factory.domain.model;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * The moments of a build.
 *
 * @param availableAt from when the runner may take it
 * @param claimedAt when the runner took it
 * @param heartbeatAt when the runner last said that it holds it
 */
public record BuildTimes(
    Instant availableAt, @Nullable Instant claimedAt, @Nullable Instant heartbeatAt) {

  /** A build that nobody has taken yet. */
  public static BuildTimes queuedFor(Instant availableAt) {
    return new BuildTimes(availableAt, null, null);
  }
}
