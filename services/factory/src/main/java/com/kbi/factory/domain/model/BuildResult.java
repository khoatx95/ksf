package com.kbi.factory.domain.model;

import java.util.List;

/**
 * How a build ended: its status, the errors to read first, the libraries the mirror did not have
 * and the log.
 */
public record BuildResult(
    BuildStatus status, List<String> errors, List<String> missingLibraries, String log) {

  /** Keeps its own copies; a build that is still open has no result. */
  public BuildResult {
    if (status.isOpen()) {
      throw new IllegalArgumentException("A result ends a build");
    }
    errors = List.copyOf(errors);
    missingLibraries = List.copyOf(missingLibraries);
  }

  /** The sandbox could not do its part. */
  public static BuildResult outage(String reason) {
    return new BuildResult(BuildStatus.OUTAGE, List.of(reason), List.of(), "");
  }
}
