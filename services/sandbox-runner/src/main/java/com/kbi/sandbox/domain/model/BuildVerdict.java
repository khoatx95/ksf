package com.kbi.sandbox.domain.model;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The report of one build: what came of it, the errors to read first, the libraries the mirror did
 * not have, the log and, when it was asked for and the build passed, the review.
 */
public record BuildVerdict(
    BuildOutcome outcome,
    List<String> errors,
    List<String> missingLibraries,
    String log,
    @Nullable ReviewReport review) {

  /** Keeps its own copies. */
  public BuildVerdict {
    errors = List.copyOf(errors);
    missingLibraries = List.copyOf(missingLibraries);
  }

  /** The build passed. */
  public static BuildVerdict passed(String log) {
    return new BuildVerdict(BuildOutcome.PASSED, List.of(), List.of(), log, null);
  }

  /** The code is at fault. */
  public static BuildVerdict failed(List<String> errors, String log) {
    return new BuildVerdict(BuildOutcome.FAILED, errors, List.of(), log, null);
  }

  /** The build passed and was reviewed; what the review found is for the factory to judge. */
  public static BuildVerdict reviewed(ReviewReport review, String log) {
    return new BuildVerdict(BuildOutcome.PASSED, List.of(), List.of(), log, review);
  }

  /** The mirror lacks these libraries. */
  public static BuildVerdict missing(List<String> libraries, String log) {
    List<String> errors =
        libraries.stream().map(name -> "The library mirror does not have " + name).toList();
    return new BuildVerdict(BuildOutcome.LIBRARY_MISSING, errors, libraries, log, null);
  }

  /** The sandbox could not do its part. */
  public static BuildVerdict outage(String reason, String log) {
    return new BuildVerdict(BuildOutcome.OUTAGE, List.of(reason), List.of(), log, null);
  }
}
